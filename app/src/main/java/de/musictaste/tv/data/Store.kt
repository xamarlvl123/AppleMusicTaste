package de.musictaste.tv.data

import android.content.Context
import de.musictaste.tv.logic.Keys
import de.musictaste.tv.logic.Rating
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Tag(val name: String, val color: String)

/** Was MusicTaste über einen Song weiß */
data class SongInfo(val rating: Int? = null, val importedPlays: Int = 0, val tvPlays: Int = 0, val tags: List<Tag> = emptyList()) {
    val plays get() = importedPlays + tvPlays
}

data class AlbumScore(val value: Double?, val manual: Boolean, val ratedSongs: Int)

data class Taste(
    val songs: Map<String, SongInfo> = emptyMap(),
    private val albumSongs: Map<String, Set<String>> = emptyMap(),
    private val albumRatings: Map<String, Int> = emptyMap(),
) {
    fun song(key: String): SongInfo = songs[key] ?: EMPTY

    /** Albumwertung = Schnitt der bewerteten Songs, außer du hast selbst eine Zahl gesetzt. */
    fun album(key: String): AlbumScore {
        val ratings = albumSongs[key].orEmpty().map { songs[it]?.rating }
        val manual = albumRatings[key]
        return AlbumScore(manual?.toDouble() ?: Rating.average(ratings), manual != null, ratings.count { it != null })
    }

    internal fun withSong(key: String, change: (SongInfo) -> SongInfo) = copy(songs = songs + (key to change(song(key))))
    internal fun withAlbumSongs(key: String, songKeys: Set<String>) = copy(albumSongs = albumSongs + (key to (albumSongs[key].orEmpty() + songKeys)))
    internal fun withAlbumRating(key: String, rating: Int?) = copy(albumRatings = if (rating == null) albumRatings - key else albumRatings + (key to rating))

    private companion object { val EMPTY = SongInfo() }
}

/**
 * Bewertungen, Wiedergaben und Tags.
 *
 * Warum alles auch im Speicher liegt: Beim Blättern braucht jede Zeile sofort Farbe und Zahl. Eine Datenbank-Abfrage
 * je Zeile würde ruckeln. Geschrieben wird immer zusätzlich in die Datenbank, sie ist die Wahrheit.
 */
class Store(context: Context) {
    private val dao = MusicDatabase.open(context).dao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writing = Mutex()
    private val _taste = MutableStateFlow(Taste())
    val taste: StateFlow<Taste> = _taste.asStateFlow()

    init { write { reload() } }

    /** Schreiben der Reihe nach, damit nie ein älterer Stand einen neueren überholt. */
    private fun write(block: suspend () -> Unit) = scope.launch { writing.withLock { block() } }

    private suspend fun reload() {
        val plays = dao.playCounts().associate { it.key to it.plays }
        val tags = dao.tags().groupBy({ it.songKey }, { Tag(it.name, it.color) })
        val songs = HashMap<String, SongInfo>()
        for (s in dao.songs()) songs[s.key] = SongInfo(s.rating, s.importedPlays, plays[s.key] ?: 0, tags[s.key].orEmpty())
        for ((key, count) in plays) if (key !in songs) songs[key] = SongInfo(tvPlays = count)
        val albumSongs = dao.albumSongs().groupBy({ it.albumKey }, { it.songKey }).mapValues { it.value.toSet() }
        val albumRatings = dao.albums().mapNotNull { a -> a.rating?.let { a.key to it } }.toMap()
        _taste.value = Taste(songs, albumSongs, albumRatings)
    }

    fun rateSong(key: String, title: String, artist: String, album: String, rating: Int?) {
        require(rating == null || rating in Rating.RANGE)
        if (!Keys.isUsable(key)) return
        val now = System.currentTimeMillis()
        val albumKey = Keys.album(artist, album).takeIf { album.isNotBlank() && Keys.isUsable(it) }
        write {
            dao.rateSong(SongRow(key, title, artist), rating, now)
            if (albumKey != null) dao.addAlbumSongs(listOf(AlbumSongRow(albumKey, key)))
            _taste.update { t -> t.withSong(key) { it.copy(rating = rating) }.let { if (albumKey != null) it.withAlbumSongs(albumKey, setOf(key)) else it } }
        }
    }

    /** @param rating null = wieder den Schnitt der Songs nehmen */
    fun rateAlbum(key: String, name: String, artist: String, rating: Int?) {
        require(rating == null || rating in Rating.RANGE)
        if (!Keys.isUsable(key)) return
        write {
            dao.rateAlbum(AlbumRow(key, name, artist), rating, System.currentTimeMillis())
            _taste.update { it.withAlbumRating(key, rating) }
        }
    }

    /** Merken, welche Songs zu einem Album gehören, damit der Schnitt auch auf der Startseite stimmt. */
    fun rememberAlbum(albumKey: String, songKeys: Collection<String>) {
        if (!Keys.isUsable(albumKey)) return
        val usable = songKeys.filter(Keys::isUsable).toSet()
        write {
            dao.addAlbumSongs(usable.map { AlbumSongRow(albumKey, it) })
            _taste.update { it.withAlbumSongs(albumKey, usable) }
        }
    }

    fun addPlay(song: NowPlaying, startedAt: Long, listenedMs: Long) {
        if (!Keys.isUsable(song.key)) return
        write {
            dao.addPlay(PlayRow(startedAt / 1000, song.key, song.artist, song.title, song.album, listenedMs))
            _taste.update { t -> t.withSong(song.key) { it.copy(tvPlays = it.tvPlays + 1) } }
        }
    }

    /** Bei Bewertungen gewinnt die neuere, wie beim Abgleich in MusicTaste. Wiedergaben und Tags kommen frisch. */
    suspend fun applyImport(data: ImportData) = writing.withLock {
        val own = dao.songs().associateBy { it.key }
        val rows = data.songs.map { s ->
            val mine = own[s.key]
            if (mine == null) s
            // Auch „am Fernseher entfernt“ hat ein ratedAt und zählt damit als Änderung.
            else if ((mine.ratedAt ?: 0) >= (s.ratedAt ?: 0)) mine.copy(importedPlays = s.importedPlays)
            else mine.copy(rating = s.rating, ratedAt = s.ratedAt, importedPlays = s.importedPlays)
        }
        dao.replaceImport(rows, data.albumSongs, data.tags)
        reload()
    }
}
