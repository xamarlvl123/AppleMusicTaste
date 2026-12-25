package de.musictaste.tv.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.musictaste.tv.App
import de.musictaste.tv.data.Item
import de.musictaste.tv.data.NowPlaying
import de.musictaste.tv.data.Page
import de.musictaste.tv.data.Track
import de.musictaste.tv.web.AppleError
import de.musictaste.tv.web.Connection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

enum class Tab(val label: String) { HOME("Jetzt hören"), LIBRARY("Mediathek"), SETTINGS("Einstellungen") }

sealed interface Screen {
    data object Root : Screen
    data class Detail(val item: Item) : Screen
    data object Player : Screen
    data object Import : Screen
}

/**
 * Ein geöffneter Bildschirm mit Gedächtnis: Wo stand der Fokus, wie weit war gescrollt?
 * Damit landest du nach „Zurück“ genau auf dem Album, von dem du kamst.
 */
class Entry(val screen: Screen, var focus: String) {
    private val lists = HashMap<String, LazyListState>()
    private val grids = HashMap<String, LazyGridState>()
    fun list(name: String) = lists.getOrPut(name) { LazyListState() }
    fun grid(name: String) = grids.getOrPut(name) { LazyGridState() }
    /** erhöhen = „hol dir den Fokus zurück“ */
    var refocus by mutableIntStateOf(0)
}

/** Eine Liste von Apple, die beim Blättern nachlädt */
class Feed<T>(private val scope: CoroutineScope, private val load: suspend (Int) -> Page<T>) {
    val items = mutableStateListOf<T>()
    var loading by mutableStateOf(false); private set
    var loaded by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    private var next = 0
    private var loadedAt = 0L

    fun first() { if (!loaded && !loading) fetch(0) }
    fun more() { if (loaded && next > 0 && !loading) fetch(next) }
    fun refresh() { if (!loading) fetch(0) }
    /** Nach ein paar Minuten nochmal nachsehen, zum Beispiel bei „Zuletzt gehört“ */
    fun refreshIfOld() { if (loaded && SystemClock.elapsedRealtime() - loadedAt > 180_000) refresh() }

    private fun fetch(offset: Int) {
        loading = true
        scope.launch {
            try {
                val page = load(offset)
                if (offset == 0) { if (items.toList() != page.items) { items.clear(); items.addAll(page.items) } } else items.addAll(page.items)
                next = page.next
                loaded = true
                loadedAt = SystemClock.elapsedRealtime()
                error = null
            } catch (e: AppleError) {
                error = e.message
            } finally { loading = false }
        }
    }
    fun clear() { items.clear(); loaded = false; next = 0; error = null }
}

sealed interface RateTarget {
    val title: String; val artist: String; val art: String
    data class Song(val key: String, override val title: String, override val artist: String, val album: String, override val art: String) : RateTarget
    data class Album(val key: String, override val title: String, override val artist: String, override val art: String) : RateTarget
}

class AppState(val app: App, private val scope: CoroutineScope) {
    val apple = app.apple
    val store = app.store
    private val prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE)

    var tab by mutableStateOf(Tab.HOME)
    var part by mutableStateOf(Part.ADDED)
    val stack = mutableStateListOf(Entry(Screen.Root, "tab:HOME"))
    val top get() = stack.last()
    var rating by mutableStateOf<RateTarget?>(null); private set
    var lyrics by mutableStateOf(prefs.getBoolean("lyrics", false)); private set
    /** Farbe des Covers unter dem Fokus, färbt den Hintergrund */
    var glow by mutableStateOf("")

    val recent = Feed(scope) { apple.items("recent", it).let { p -> p.copy(items = p.items.filter { i -> i.kind == "album" || i.kind == "playlist" }) } }
    val added = Feed(scope) { apple.items("added", it).let { p -> p.copy(items = p.items.filter { i -> i.kind == "album" || i.kind == "playlist" }) } }
    val playlists = Feed(scope) { apple.items("playlists", it) }
    val albums = Feed(scope) { apple.items("albums", it) }
    val songs = Feed(scope) { apple.songs(it) }
    private val feeds = listOf(recent, added, playlists, albums, songs)

    private val trackCache = object : LinkedHashMap<String, List<Track>>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Track>>?) = size > 20
    }

    init {
        scope.launch {
            apple.connection.collect {
                if (it == Connection.READY) { recent.refresh(); playlists.first(); albums.first(); added.first() }
                if (it == Connection.SIGNED_OUT) { feeds.forEach { f -> f.clear() }; trackCache.clear() }
            }
        }
    }

    fun open(screen: Screen, focus: String) { stack += Entry(screen, focus) }
    fun open(item: Item) = open(Screen.Detail(item), "play")
    fun openPlayer() { if (top.screen != Screen.Player) open(Screen.Player, "toggle") }

    /** @return false, wenn es nichts mehr zum Zurückgehen gibt */
    fun back(): Boolean {
        if (rating != null) { closeRating(); return true }
        if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }
        // Im Bildschirm unten → erst nach oben zu den Reitern, dann zur Startseite, dann raus
        val here = "tab:$tab"
        if (top.focus != here) {
            top.list("home").requestScrollToItem(0)
            top.focus = here; top.refocus++
            return true
        }
        if (tab != Tab.HOME) { tab = Tab.HOME; top.focus = "tab:HOME"; top.refocus++; return true }
        return false
    }

    suspend fun tracks(item: Item): List<Track> = trackCache[item.id] ?: apple.tracks(item).also { list ->
        trackCache[item.id] = list
        if (item.isAlbum) store.rememberAlbum(item.albumKey, list.map { it.key })
    }

    fun toggleLyrics() { lyrics = !lyrics; prefs.edit().putBoolean("lyrics", lyrics).apply() }

    // ---------- Bewerten ----------

    fun rate(target: RateTarget) { rating = target }
    fun rate(t: Track) = rate(RateTarget.Song(t.key, t.title, t.artist, t.album, t.art))
    fun rate(n: NowPlaying) = rate(RateTarget.Song(n.key, n.title, n.artist, n.album, n.art))

    /** Menü-Taste */
    fun menu() {
        if (rating != null) return closeRating()
        val now = apple.now.value
        if (now == null) apple.say("Spiele zuerst einen Song ab, dann kannst du ihn bewerten.") else rate(now)
    }

    fun saveRating(value: Int?) {
        when (val t = rating) {
            is RateTarget.Song -> store.rateSong(t.key, t.title, t.artist, t.album, value)
            is RateTarget.Album -> store.rateAlbum(t.key, t.title, t.artist, value)
            null -> Unit
        }
        closeRating()
    }

    fun closeRating() { rating = null; top.refocus++ }
}
