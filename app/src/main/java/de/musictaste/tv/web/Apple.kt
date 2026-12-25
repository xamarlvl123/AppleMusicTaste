package de.musictaste.tv.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import de.musictaste.tv.BuildConfig
import de.musictaste.tv.data.Item
import de.musictaste.tv.data.LyricLine
import de.musictaste.tv.data.NowPlaying
import de.musictaste.tv.data.Page
import de.musictaste.tv.data.Playback
import de.musictaste.tv.data.Track
import de.musictaste.tv.data.list
import de.musictaste.tv.data.page
import de.musictaste.tv.data.toItem
import de.musictaste.tv.data.toNowPlaying
import de.musictaste.tv.data.toPlayback
import de.musictaste.tv.data.toTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

enum class Connection { LOADING, SIGNED_OUT, READY, FAILED }

/** Fehler mit einem deutschen Satz, den man so anzeigen kann */
class AppleError(message: String) : Exception(message)

/**
 * Der unsichtbare Webplayer und der Draht zu ihm.
 *
 * Bild dazu: Apples Webseite ist die Stereoanlage im Schrank, unsere Oberfläche ist die Fernbedienung. Diese Klasse
 * ist das Kabel dazwischen. Was auf Apples Seite passiert, steht nur in assets/apple.js.
 *
 * Gelernt von AMTV (© 2026 megarohas, MIT-Lizenz): Desktop-Kennung, Popup für die Anmeldung, Land des Kontos merken.
 */
class Apple {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private val _connection = MutableStateFlow(Connection.LOADING)
    val connection: StateFlow<Connection> = _connection.asStateFlow()
    private val _now = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = _now.asStateFlow()
    private val _playback = MutableStateFlow(Playback())
    val playback: StateFlow<Playback> = _playback.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Kurze Hinweise für unten im Bild */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** true = Apples echte Seite ist zu sehen und wird mit dem Mauszeiger bedient */
    private val _site = MutableStateFlow(false)
    val site: StateFlow<Boolean> = _site.asStateFlow()

    var demo = false
        private set
    var webViewVersion = "?"
        private set

    private var context: MutableContextWrapper? = null
    private var pages: FrameLayout? = null
    private var web: WebView? = null
    private val popups = ArrayList<WebView>()
    private val waiting = HashMap<Int, CompletableDeferred<JSONObject>>()
    private var nextId = 0
    private var storefrontReloads = 0

    // ---------- Aufbauen ----------

    /** Den Webplayer in die Activity hängen. Er überlebt sie, damit die Musik weiterläuft. */
    fun attach(activity: Activity, demo: Boolean): View {
        val wrapper = context ?: MutableContextWrapper(activity).also { context = it }
        wrapper.baseContext = activity
        if (this.demo != demo) { this.demo = demo; dropPages() }
        val frame = pages ?: FrameLayout(wrapper).also { pages = it }
        (frame.parent as? FrameLayout)?.removeView(frame)
        if (web == null) open()
        return frame
    }

    fun detach(activity: Activity) {
        val wrapper = context ?: return
        if (wrapper.baseContext === activity) {
            (pages?.parent as? FrameLayout)?.removeView(pages)
            wrapper.baseContext = activity.applicationContext
        }
    }

    private fun open() {
        _connection.value = Connection.LOADING
        val view = newPage()
        web = view
        view.addJavascriptInterface(Bridge(), "MTNative")
        pages!!.addView(view, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        view.loadUrl(startUrl())
        watchLoading(view)
    }

    /** Lädt die Seite endlos (WLAN weg?), soll das nicht als schwarzer Bildschirm enden. */
    private fun watchLoading(view: WebView) = handler.postDelayed({
        if (web === view && _connection.value == Connection.LOADING) _connection.value = Connection.FAILED
    }, 75_000)

    fun reload() { dropPages(); open() }

    private fun dropPages() {
        for (p in popups + listOfNotNull(web)) { pages?.removeView(p); p.destroy() }
        popups.clear()
        web = null
        failWaiting("Der Webplayer wurde neu gestartet.")
        _now.value = null
        _playback.value = Playback()
    }

    private fun prefs() = context!!.getSharedPreferences("app", Context.MODE_PRIVATE)

    /** Die Suchseite, weil sie als einzige keine bewegten Cover lädt. Das schont den Stick. */
    private fun startUrl(): String = "https://$HOST/${prefs().getString("storefront", "de")}/search" + if (demo && demoSignedOut) "?abgemeldet" else ""
    var demoSignedOut = false

    @SuppressLint("SetJavaScriptEnabled")
    private fun newPage(): WebView = WebView(context!!).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            // Apples Anmeldung ist ein eigenes Fenster, das seinem Öffner Bescheid gibt.
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            allowFileAccess = false
            allowContentAccess = false
            // Als normaler Desktop-Browser melden, sonst schickt Apple zur Handy-App.
            val major = Regex("""Chrome/(\d+)""").find(userAgentString)?.groupValues?.get(1) ?: "120"
            webViewVersion = major
            userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        setBackgroundColor(Color.rgb(12, 10, 24))
        isFocusable = _site.value
        isFocusableInTouchMode = _site.value
        webViewClient = client
        webChromeClient = chrome
    }

    // ---------- Apples echte Seite zeigen (Anmeldung, Notausgang) ----------

    /** Die oberste Seite: ein Anmeldefenster oder der Webplayer selbst */
    fun topPage(): WebView? = popups.lastOrNull() ?: web

    fun showSite(show: Boolean) {
        _site.value = show
        for (p in popups + listOfNotNull(web)) { p.isFocusable = show; p.isFocusableInTouchMode = show }
        if (show) topPage()?.requestFocus() else while (popups.isNotEmpty()) closePopup(popups.last())
        main.launch { runCatching { call("show", JSONObject().put("site", show)) } }
    }

    fun signIn() {
        showSite(true)
        send("signIn")
    }

    /** Zurück-Taste auf Apples Seite: Fenster zu, dann eine Seite zurück, dann wieder unsere Oberfläche. */
    fun siteBack() {
        val top = topPage()
        when {
            popups.isNotEmpty() -> { closePopup(popups.last()); if (_connection.value == Connection.SIGNED_OUT) showSite(false) }
            top != null && top.canGoBack() && _connection.value == Connection.READY -> top.goBack()
            else -> showSite(false)
        }
    }

    private fun closePopup(p: WebView) {
        if (!popups.remove(p)) return
        pages?.removeView(p)
        p.destroy()
        CookieManager.getInstance().flush()
        if (_site.value) topPage()?.requestFocus()
    }

    fun signOut() {
        main.launch {
            runCatching { call("signOut") }
            CookieManager.getInstance().flush()
            reload()
        }
    }

    // ---------- Aufrufe an apple.js ----------

    /** Eine Funktion aus apple.js aufrufen und auf die Antwort warten. */
    suspend fun call(name: String, args: JSONObject = JSONObject()): JSONObject = withContext(Dispatchers.Main.immediate) {
        val view = web ?: throw AppleError("Der Webplayer ist noch nicht da.")
        val id = ++nextId
        val answer = CompletableDeferred<JSONObject>()
        waiting[id] = answer
        try {
            view.evaluateJavascript("window.__mt?(__mt.call($id,'$name',$args),1):0") { if (it == "0") answer.completeExceptionally(AppleError("Apples Webplayer lädt noch.")) }
            withTimeout(45_000) { answer.await() }
        } catch (_: TimeoutCancellationException) {
            throw AppleError("Apple antwortet nicht. Prüfe das WLAN.")
        } finally {
            waiting.remove(id)
        }
    }

    /** Aufruf ohne Ergebnis, Fehler landen als Hinweis im Bild. */
    fun send(name: String, args: JSONObject = JSONObject()) {
        main.launch { try { call(name, args) } catch (e: AppleError) { _messages.emit(e.message!!) } }
    }

    fun say(text: String) { _messages.tryEmit(text) }

    private fun failWaiting(text: String) { waiting.values.toList().forEach { it.completeExceptionally(AppleError(text)) } }

    suspend fun items(list: String, offset: Int = 0): Page<Item> = call(list, JSONObject().put("offset", offset)).page { it.toItem() }
    suspend fun songs(offset: Int = 0): Page<Track> = call("songs", JSONObject().put("offset", offset)).page { it.toTrack() }
    suspend fun tracks(item: Item): List<Track> = call("tracks", JSONObject().put("kind", item.kind).put("id", item.id)).list("items") { it.toTrack() }
    suspend fun lyrics(catalogId: String): List<LyricLine> =
        if (catalogId.isEmpty()) emptyList() else call("lyrics", JSONObject().put("id", catalogId)).list("lines") { LyricLine(it.optLong("start"), it.optString("text")) }

    fun play(item: Item, index: Int = -1, shuffle: Boolean = false) =
        send("play", JSONObject().put("kind", item.kind).put("id", item.id).put("index", index).put("shuffle", shuffle))
    fun playSongs(ids: List<String>, index: Int) = send("playSongs", JSONObject().put("ids", JSONArray(ids)).put("index", index))
    fun toggle() = send("toggle")
    fun resume() = send("resume")
    fun pause() = send("pause")
    fun next() = send("next")
    fun prev() = send("prev")
    fun shuffle() = send("shuffle")
    fun repeat() = send("repeat")
    fun seek(positionMs: Long) {
        val p = _playback.value
        val target = positionMs.coerceIn(0, maxOf(0, p.durationMs - 1000))
        _playback.value = p.copy(positionMs = target, at = SystemClock.elapsedRealtime())   // sofort zeigen, nicht erst nach Apples Antwort
        send("seek", JSONObject().put("position", target))
    }

    // ---------- Meldungen von apple.js ----------

    /** Nur diese zwei Funktionen sieht Apples Seite von uns. Sie nehmen Text an, mehr nicht. */
    private inner class Bridge {
        @JavascriptInterface
        fun result(id: Int, ok: Boolean, text: String) {
            handler.post { waiting[id]?.let { if (ok) it.complete(JSONObject(text)) else it.completeExceptionally(AppleError(text)) } }
        }

        @JavascriptInterface
        fun event(name: String, json: String) { handler.post { onEvent(name, JSONObject(json)) } }
    }

    private fun onEvent(name: String, data: JSONObject) {
        when (name) {
            "auth" -> onAuth(data)
            "now" -> _now.value = data.toNowPlaying()
            "playback" -> _playback.value = data.toPlayback(SystemClock.elapsedRealtime())
            "error" -> say(data.optString("text"))
            "storefront" -> {
                val account = data.optString("account")
                prefs().edit().putString("storefront", account).apply()
                // Falsches Land: einmal neu öffnen, sonst lässt Apple die Songs nicht abspielen.
                if (account != data.optString("page") && storefrontReloads++ == 0) handler.post { reload() }
            }
        }
    }

    private fun onAuth(data: JSONObject) {
        if (data.optBoolean("signedIn")) {
            val wasReady = _connection.value == Connection.READY
            _connection.value = Connection.READY
            CookieManager.getInstance().flush()   // Anmeldung sofort sichern, falls der Stick gleich ausgeschaltet wird
            if (!wasReady || !_site.value) showSite(false)   // gerade angemeldet → zurück in unsere Oberfläche
        } else {
            _connection.value = if (data.has("error")) Connection.FAILED else Connection.SIGNED_OUT
            if (!_site.value) showSite(false)
        }
    }

    // ---------- WebView-Rückrufe ----------

    private fun isApple(uri: Uri?): Boolean = uri?.host.let { it == "apple.com" || it?.endsWith(".apple.com") == true }

    private fun inject(view: WebView, url: String?) {
        if (view === web && url != null && Uri.parse(url).host == HOST) view.evaluateJavascript(script, null)
    }
    private val script by lazy { context!!.assets.open("apple.js").bufferedReader().readText() }

    private val client = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (!BuildConfig.DEBUG || !demo || request.url.host != HOST) return null
            // Übungsmodus zum Testen ohne Konto: statt Apples Seite kommt ein kleiner Nachbau aus der Debug-App.
            val name = if (request.isForMainFrame) "index.html" else request.url.lastPathSegment ?: return null
            val type = if (name.endsWith(".jpg")) "image/jpeg" else "text/html"
            return runCatching { WebResourceResponse(type, "utf-8", view.context.assets.open("demo/$name")) }.getOrNull()
        }

        /** Links wie „music://“ oder „itms://“ würden eine App suchen, die es hier nicht gibt. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.url.scheme != "https"

        override fun onPageCommitVisible(view: WebView, url: String) = inject(view, url)
        override fun onPageFinished(view: WebView, url: String) = inject(view, url)

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (view === web && request.isForMainFrame) _connection.value = Connection.FAILED
        }

        /** Wird der Speicher knapp, beendet Android die Webseite. Dann neu öffnen statt abstürzen. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view === web) handler.post { reload() } else closePopup(view)
            return true
        }
    }

    private val chrome = object : WebChromeClient() {
        /** Widevine für die Musik erlauben. Alles andere (Mikrofon, Kamera …) ablehnen, und immer nur für Apple. */
        override fun onPermissionRequest(request: PermissionRequest) {
            if (isApple(request.origin) && PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID in request.resources) {
                request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
            } else request.deny()
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            val popup = newPage()
            popups += popup
            pages!!.addView(popup, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            (resultMsg.obj as WebView.WebViewTransport).webView = popup
            resultMsg.sendToTarget()
            if (_site.value) popup.requestFocus()
            return true
        }

        override fun onCloseWindow(window: WebView) = closePopup(window)

        /** Nur unsere eigenen Zeilen ins Protokoll, nie die von Apples Seite. */
        override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
            if (message.message().startsWith("MusicTaste:")) Log.i("MusicTaste", message.message())
            return true
        }
    }

    private companion object { const val HOST = "music.apple.com" }
}
