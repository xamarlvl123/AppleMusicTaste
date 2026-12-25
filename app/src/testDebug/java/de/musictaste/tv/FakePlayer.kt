package de.musictaste.tv

import android.webkit.ValueCallback
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWebView

/**
 * Ersatz für den Webplayer im Test: antwortet auf dieselben Aufrufe wie apple.js, nur ohne Browser.
 * Ob apple.js selbst stimmt, prüft der Emulator-Test (tools/emulator.sh) mit einem echten WebView.
 */
@Implements(WebView::class)
class FakePlayer : ShadowWebView() {
    companion object {
        var signedIn = true
        val calls = ArrayList<String>()
        private val covers = listOf("a3235f", "7a4a12", "14506b", "3a1c70", "145a34", "6d120f", "16306e", "6b5310", "5c1468", "0f5f5a", "6b0f12", "2c1a6e")
        private val albums = listOf("Neonregen" to "Luma Vale", "Currents of Glass" to "The Paper Moons", "Tiefsee" to "Oktavia", "Violet Static" to "Mira Sol", "Wintergarten" to "Haus Nord", "Red Room Radio" to "Kilo Club", "Blaue Stunde" to "Oktavia", "Goldrausch" to "Jano Ferro", "Afterglow" to "Luma Vale", "Moosgrün" to "Haus Nord", "Rostrot" to "Jano Ferro", "Indigo Letters" to "Mira Sol")
        private val songs = listOf("Let It Shine", "Nangs", "Der Moment", "Yes, I’m Changing", "Irgendwann", "Gossip", "The Less I Know", "Past Life", "Disciples", "Same Old Mistakes (feat. Mira Sol)")
        private fun art(i: Int) = "file:///android_asset/demo/cover${i % 12}.jpg"
        private fun json(vararg p: Pair<String, Any?>) = JSONObject().apply { p.forEach { (k, v) -> put(k, v) } }
        private fun album(i: Int) = json("id" to "l.$i", "type" to "library-albums", "kind" to "album", "title" to albums[i].first, "subtitle" to albums[i].second, "art" to art(i), "color" to covers[i], "year" to "${2015 + i}", "count" to 10)
        private fun playlist(i: Int) = json("id" to "p.$i", "type" to "library-playlists", "kind" to "playlist", "title" to listOf("Gym", "Spätschicht", "Lieblinge 2026", "Autofahrt", "Sonntag", "Zum Einschlafen", "Deep Focus")[i], "subtitle" to "", "art" to art(i * 5 + 2), "color" to covers[(i * 5 + 2) % 12], "year" to "", "count" to 0)
        private fun track(a: Int, n: Int, index: Int) = json("id" to "i.$a-$n", "index" to index, "catalogId" to "100$a$n", "title" to songs[n], "artist" to albums[a].second, "album" to albums[a].first, "art" to art(a), "color" to covers[a], "duration" to 150_000 + (a * 37 + n * 53) % 140 * 1000, "number" to n + 1, "playable" to (n != 7))
        fun page(list: List<Any>) = json("items" to JSONArray(list), "next" to 0)
    }

    private var bridge: Any? = null
    private var queue: List<JSONObject> = emptyList()
    private var at = 0
    var playing = false
    private var position = 0L

    private fun send(method: String, vararg args: Any) {
        val m = bridge!!.javaClass.methods.first { it.name == method }
        m.isAccessible = true
        m.invoke(bridge, *args)
    }
    private fun event(name: String, data: JSONObject) = send("event", name, data.toString())

    @Implementation
    override fun addJavascriptInterface(obj: Any, name: String) { bridge = obj }

    @Implementation
    override fun evaluateJavascript(script: String, callback: ValueCallback<String>?) {
        val call = Regex("""__mt\.call\((\d+),'(\w+)',(.*),1\):0$""").find(script)
        callback?.onReceiveValue("1")
        if (call == null) return
        val (id, name, args) = call.destructured
        calls += "$name ${args.dropLast(1)}"
        send("result", id.toInt(), true, answer(name, JSONObject(args.dropLast(1))).toString())
    }

    @Implementation
    override fun loadUrl(url: String) { event("auth", json("signedIn" to signedIn)) }

    private fun answer(name: String, a: JSONObject): JSONObject = when (name) {
        "recent" -> page(listOf(album(1), playlist(0), album(0), album(5), album(3), playlist(2), album(8)))
        "added" -> page((11 downTo 4).map { album(it) })
        "playlists" -> page((0..6).map { playlist(it) })
        "albums" -> page((0..11).map { album(it) })
        "songs" -> page((0 until 40).map { track(it % 12, it % 10, 0) })
        "tracks" -> page(tracks(a.getString("id")))
        "play" -> { queue = tracks(a.getString("id")); at = maxOf(0, a.optInt("index", 0)); playing = true; position = 63_000; changed(); JSONObject() }
        "toggle" -> { playing = !playing; playback(); JSONObject() }
        "next" -> { at = minOf(queue.lastIndex, at + 1); position = 0; changed(); JSONObject() }
        "lyrics" -> json("lines" to JSONArray((0 until 40).map { json("start" to 4000L * it, "text" to listOf("Die Stadt schläft unter Neonlicht", "und ich lauf dir hinterher", "Sag mir, siehst du mich nicht", "oder willst du’s nicht mehr", "Alles dreht sich, alles steht")[it % 5]) }))
        "widevine" -> json("ok" to true)
        else -> JSONObject()
    }
    private fun tracks(id: String): List<JSONObject> {
        val n = id.drop(2).toInt()
        return if (id.startsWith("l.")) songs.indices.map { track(n, it, it) } else (0 until 24).map { track((n + it * 5) % 12, (it * 3 + n) % 10, it) }
    }
    private fun side(i: Int) = queue.getOrNull(i)?.let { json("title" to it.getString("title"), "artist" to it.getString("artist"), "art" to it.getString("art")) }
    private fun changed() {
        event("now", JSONObject(queue[at].toString()).put("prev", side(at - 1) ?: JSONObject.NULL).put("next", side(at + 1) ?: JSONObject.NULL))
        playback()
    }
    private fun playback() = event("playback", json("playing" to playing, "loading" to false, "position" to position, "duration" to queue[at].getLong("duration"), "shuffle" to false, "repeat" to 0, "preview" to false))
}
