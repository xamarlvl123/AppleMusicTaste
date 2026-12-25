package de.musictaste.tv.data

import de.musictaste.tv.logic.Keys
import org.json.JSONArray
import org.json.JSONObject

/** Album oder Playlist aus Apple Music */
data class Item(
    val id: String, val type: String, val kind: String, val title: String, val subtitle: String,
    val art: String, val color: String, val year: String, val count: Int,
) {
    val isAlbum get() = kind == "album"
    val albumKey = if (isAlbum) Keys.album(subtitle, title) else ""
}

data class Track(
    val id: String, val index: Int, val catalogId: String, val title: String, val artist: String, val album: String,
    val art: String, val color: String, val durationMs: Long, val number: Int, val playable: Boolean,
) {
    /** Damit finden sich Bewertung, Wiedergaben und Tags. */
    val key = Keys.song(artist, title)
}

/** Nachbar in der Warteschlange (Cover links und rechts im Player) */
data class Neighbor(val title: String, val artist: String, val art: String)

data class NowPlaying(
    val id: String, val catalogId: String, val title: String, val artist: String, val album: String,
    val art: String, val color: String, val prev: Neighbor?, val next: Neighbor?,
) {
    val key = Keys.song(artist, title)
}

data class Playback(
    val playing: Boolean = false, val loading: Boolean = false, val positionMs: Long = 0, val durationMs: Long = 0,
    val shuffle: Boolean = false, val repeat: Int = 0, val preview: Boolean = false,
    /** Wann diese Meldung kam (SystemClock.elapsedRealtime). Dazwischen läuft die Anzeige selbst weiter. */
    val at: Long = 0,
) {
    fun positionAt(now: Long): Long =
        if (playing) (positionMs + now - at).coerceIn(0, maxOf(durationMs, positionMs)) else positionMs
}

data class LyricLine(val startMs: Long, val text: String)

data class Page<T>(val items: List<T>, val next: Int)

// ---------- JSON aus apple.js → Klassen ----------

private fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }
fun <T> JSONObject.list(name: String, map: (JSONObject) -> T): List<T> = optJSONArray(name)?.objects()?.map(map) ?: emptyList()
fun <T> JSONObject.page(map: (JSONObject) -> T) = Page(list("items", map), optInt("next"))

fun JSONObject.toItem() = Item(
    optString("id"), optString("type"), optString("kind"), optString("title"), optString("subtitle"),
    optString("art"), optString("color"), optString("year"), optInt("count"),
)

fun JSONObject.toTrack() = Track(
    optString("id"), optInt("index"), optString("catalogId"), optString("title"), optString("artist"), optString("album"),
    optString("art"), optString("color"), optLong("duration"), optInt("number"), optBoolean("playable", true),
)

private fun JSONObject.neighbor(name: String) = optJSONObject(name)?.let { Neighbor(it.optString("title"), it.optString("artist"), it.optString("art")) }

fun JSONObject.toNowPlaying(): NowPlaying? = if (optString("id").isEmpty()) null else NowPlaying(
    optString("id"), optString("catalogId"), optString("title"), optString("artist"), optString("album"),
    optString("art"), optString("color"), neighbor("prev"), neighbor("next"),
)

fun JSONObject.toPlayback(now: Long) = Playback(
    optBoolean("playing"), optBoolean("loading"), optLong("position"), optLong("duration"),
    optBoolean("shuffle"), optInt("repeat"), optBoolean("preview"), now,
)
