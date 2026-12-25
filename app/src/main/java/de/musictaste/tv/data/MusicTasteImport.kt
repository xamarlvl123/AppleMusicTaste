package de.musictaste.tv.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import de.musictaste.tv.logic.Keys
import java.io.File

class ImportData(val songs: List<SongRow>, val albumSongs: List<AlbumSongRow>, val tags: List<TagRow>) {
    val rated get() = songs.count { it.rating != null }
    val plays get() = songs.sumOf { it.importedPlays }
}

/**
 * Liest Bewertungen, Wiedergaben und Tags aus einer MusicTaste-Datei (musictaste.sqlite).
 * Die Datei enthält auch Einstellungen mit Zugangsdaten: die Tabelle `settings` wird hier nie angefasst.
 */
object MusicTasteImport {
    fun read(file: File): ImportData {
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            require(db.hasTable("tracks") && db.hasTable("scrobbles")) { "Das ist keine MusicTaste-Datei." }

            // Wiedergaben je Schlüssel, ohne Doppelte und Ausgeblendete, abweichende Schreibweisen zugeordnet
            val plays = HashMap<String, Int>()
            db.each(
                """SELECT COALESCE(a.target, s.key) AS k, COUNT(*) FROM scrobbles s LEFT JOIN key_aliases a ON a.alias = s.key
                   WHERE s.dup = 0 AND s.hidden = 0 GROUP BY k""",
            ) { plays[it.getString(0)] = it.getInt(1) }

            val songs = LinkedHashMap<String, SongRow>()
            val albumSongs = LinkedHashSet<AlbumSongRow>()
            val keyOfTrack = HashMap<String, String>()
            db.each(
                """SELECT t.id, t.name, t.artist_names, t.match_key, t.rating, CAST(strftime('%s', t.rating_updated_at) AS INTEGER) * 1000,
                          al.name, al.artist_names FROM tracks t LEFT JOIN albums al ON al.id = t.album_id""",
            ) { c ->
                val title = c.getString(1).orEmpty(); val artist = c.getString(2).orEmpty()
                val key = Keys.song(artist, title)
                if (!Keys.isUsable(key)) return@each
                keyOfTrack[c.getString(0)] = key
                val matchKey = c.getString(3).orEmpty()
                val rating = if (c.isNull(4)) null else c.getInt(4).takeIf { it in 1..10 }
                val count = if (Keys.isUsable(matchKey)) plays[matchKey] ?: 0 else 0
                val ratedAt = if (rating == null) null else if (c.isNull(5)) 1L else c.getLong(5)
                val old = songs[key]
                val newer = (ratedAt ?: 0) > (old?.ratedAt ?: 0)
                songs[key] = SongRow(
                    key, title, artist,
                    rating = if (newer) rating else old?.rating,
                    ratedAt = if (newer) ratedAt else old?.ratedAt,
                    importedPlays = maxOf(old?.importedPlays ?: 0, count),
                )
                val album = c.getString(6)
                if (!album.isNullOrBlank()) {
                    val albumKey = Keys.album(c.getString(7).orEmpty(), album)
                    if (Keys.isUsable(albumKey)) albumSongs += AlbumSongRow(albumKey, key)
                }
            }

            // Gehört, aber in MusicTaste kein eigener Song (z. B. nur über Last.fm bekannt)
            val known = songs.keys
            for ((k, n) in plays) if (Keys.isUsable(k) && k !in known) songs[k] = SongRow(k, k.substringAfter('|'), k.substringBefore('|'), importedPlays = n)

            val tags = LinkedHashMap<Pair<String, String>, TagRow>()
            db.each("SELECT tt.track_id, g.name, g.color, g.kind FROM track_tags tt JOIN tags g ON g.id = tt.tag_id ORDER BY g.kind = 'user' DESC, g.id") { c ->
                val key = keyOfTrack[c.getString(0)] ?: return@each
                tags[key to c.getString(1)] = TagRow(key, c.getString(1), c.getString(2).orEmpty(), c.getString(3).orEmpty())
            }
            return ImportData(songs.values.toList(), albumSongs.toList(), tags.values.toList())
        } finally {
            db.close()
        }
    }

    private fun SQLiteDatabase.hasTable(name: String) =
        rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name)).use { it.moveToFirst() }

    private inline fun SQLiteDatabase.each(sql: String, row: (Cursor) -> Unit) =
        rawQuery(sql, null).use { c -> while (c.moveToNext()) row(c) }
}
