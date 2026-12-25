package de.musictaste.tv.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert

// Datenmodell, passend zu MusicTaste am PC (src/main/db/schema.ts):
//  - `key` ist derselbe Song-Schlüssel wie dort `match_key`. Eine Bewertung gilt so für alle Versionen eines Songs.
//  - `ratedAt` in Millisekunden wie dort `sync_log.at`: Beim späteren Abgleich gewinnt die neuere Änderung.
//  - `plays` hat dieselben Spalten wie dort `scrobbles`.

@Entity(tableName = "songs")
data class SongRow(
    @PrimaryKey val key: String,
    val title: String,
    val artist: String,
    /** 1–10, null = nicht bewertet */
    val rating: Int? = null,
    val ratedAt: Long? = null,
    /** Wiedergaben laut MusicTaste beim letzten Übernehmen */
    val importedPlays: Int = 0,
)

@Entity(tableName = "albums")
data class AlbumRow(
    @PrimaryKey val key: String,
    val name: String,
    val artist: String,
    /** von Hand gesetzte Albumwertung, null = Schnitt der Songs */
    val rating: Int? = null,
    val ratedAt: Long? = null,
)

@Entity(tableName = "album_songs", primaryKeys = ["albumKey", "songKey"], indices = [Index("songKey")])
data class AlbumSongRow(val albumKey: String, val songKey: String)

@Entity(tableName = "plays", primaryKeys = ["ts", "key"], indices = [Index("key")])
data class PlayRow(val ts: Long, val key: String, val artist: String, val title: String, val album: String, val msPlayed: Long, val source: String = "tv")

@Entity(tableName = "song_tags", primaryKeys = ["songKey", "name"])
data class TagRow(val songKey: String, val name: String, val color: String, val kind: String)

data class PlayCount(val key: String, val plays: Int)

@Dao
interface MusicDao {
    @Query("SELECT * FROM songs") suspend fun songs(): List<SongRow>
    @Query("SELECT * FROM albums") suspend fun albums(): List<AlbumRow>
    @Query("SELECT * FROM album_songs") suspend fun albumSongs(): List<AlbumSongRow>
    @Query("SELECT * FROM song_tags") suspend fun tags(): List<TagRow>
    @Query("SELECT `key`, COUNT(*) AS plays FROM plays GROUP BY `key`") suspend fun playCounts(): List<PlayCount>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addSong(song: SongRow)
    @Query("UPDATE songs SET rating = :rating, ratedAt = :at WHERE `key` = :key") suspend fun setSongRating(key: String, rating: Int?, at: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addAlbum(album: AlbumRow)
    @Query("UPDATE albums SET rating = :rating, ratedAt = :at WHERE `key` = :key") suspend fun setAlbumRating(key: String, rating: Int?, at: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addAlbumSongs(rows: List<AlbumSongRow>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addPlay(play: PlayRow)

    @Transaction
    suspend fun rateSong(song: SongRow, rating: Int?, at: Long) { addSong(song); setSongRating(song.key, rating, at) }

    @Transaction
    suspend fun rateAlbum(album: AlbumRow, rating: Int?, at: Long) { addAlbum(album); setAlbumRating(album.key, rating, at) }

    @Upsert suspend fun upsertSongs(rows: List<SongRow>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addTags(rows: List<TagRow>)
    @Query("DELETE FROM song_tags") suspend fun clearTags()
    @Query("UPDATE songs SET importedPlays = 0") suspend fun clearImportedPlays()

    /** Alles oder nichts: Bricht das Übernehmen ab, bleibt der alte Stand. */
    @Transaction
    suspend fun replaceImport(songs: List<SongRow>, albumSongs: List<AlbumSongRow>, tags: List<TagRow>) {
        clearImportedPlays()
        clearTags()
        songs.chunked(500).forEach { upsertSongs(it) }
        albumSongs.chunked(500).forEach { addAlbumSongs(it) }
        tags.chunked(500).forEach { addTags(it) }
    }
}

@Database(entities = [SongRow::class, AlbumRow::class, AlbumSongRow::class, PlayRow::class, TagRow::class], version = 1)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun dao(): MusicDao

    companion object {
        // Neue Spalten später nur mit einer Migration hinzufügen, nie mit „fallbackToDestructiveMigration“:
        // das würde deine Bewertungen löschen.
        fun open(context: Context): MusicDatabase = Room.databaseBuilder(context, MusicDatabase::class.java, "musictaste.sqlite").build()
    }
}
