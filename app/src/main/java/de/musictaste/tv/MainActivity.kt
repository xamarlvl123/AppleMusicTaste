package de.musictaste.tv

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import de.musictaste.tv.ui.AppState
import de.musictaste.tv.ui.Root
import de.musictaste.tv.web.Apple
import de.musictaste.tv.web.PlayerService
import de.musictaste.tv.web.Pointer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Das einzige Fenster der App, drei Schichten übereinander:
 *   unten  Apples Webplayer (unsichtbar, spielt die Musik)
 *   Mitte  MusicTaste-Oberfläche
 *   oben   Mauszeiger, nur solange Apples echte Seite zu sehen ist
 */
class MainActivity : ComponentActivity() {
    private lateinit var apple: Apple
    private lateinit var state: AppState
    private lateinit var overlay: ComposeView
    private lateinit var pointer: Pointer
    private lateinit var hint: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as App
        apple = app.apple
        val demo = BuildConfig.DEBUG && intent.getBooleanExtra("demo", false)
        apple.demoSignedOut = demo && intent.getBooleanExtra("signedOut", false)
        state = AppState(app, lifecycleScope)
        if (demo) de.musictaste.tv.data.Demo.fill(app)

        val root = FrameLayout(this)
        root.addView(apple.attach(this, demo), full())
        overlay = ComposeView(this).apply { setContent { Root(state) } }
        root.addView(overlay, full())
        pointer = Pointer(this) { apple.topPage() }
        root.addView(pointer, full())
        hint = TextView(this).apply {
            text = "Steuerkreuz = Maus bewegen   ·   OK = klicken   ·   Zurück = schließen"
            textSize = 15f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(225, 27, 23, 48))
            gravity = android.view.Gravity.CENTER
            val p = (9 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        root.addView(hint, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, android.view.Gravity.BOTTOM))
        setContentView(root)

        lifecycleScope.launch { apple.site.collect(::showSite) }
        lifecycleScope.launch {
            apple.playback.map { it.playing }.distinctUntilChanged().collect { playing ->
                // Solange Musik läuft, soll der Fire-TV-Bildschirmschoner den Player nicht verdecken.
                if (playing) { window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); runCatching { PlayerService.start(this@MainActivity) } }
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    private fun full() = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)

    private fun showSite(show: Boolean) {
        overlay.visibility = if (show) View.GONE else View.VISIBLE
        pointer.visibility = if (show) View.VISIBLE else View.GONE
        hint.visibility = pointer.visibility
        if (!show) { overlay.requestFocus(); state.top.refocus++ }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val first = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        // Diese Tasten gelten überall, egal welcher Bildschirm offen ist.
        val action: (() -> Unit)? = when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> apple::toggle
            KeyEvent.KEYCODE_MEDIA_PLAY -> apple::resume
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> apple::pause
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> apple::next
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND -> apple::prev
            KeyEvent.KEYCODE_MENU -> if (apple.site.value) null else state::menu
            else -> null
        }
        if (action != null) { if (first) action(); return true }

        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            // Erst beim Loslassen, sonst bekäme der nächste Bildschirm noch das Ende des Tastendrucks ab.
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) goBack()
            return true
        }
        if (apple.site.value && pointer.onKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun goBack() {
        if (apple.site.value) apple.siteBack()
        // Ganz am Anfang: App nur nach hinten legen, damit die Musik weiterläuft.
        else if (!state.back()) moveTaskToBack(true)
    }

    override fun onDestroy() {
        apple.detach(this)
        super.onDestroy()
    }
}
