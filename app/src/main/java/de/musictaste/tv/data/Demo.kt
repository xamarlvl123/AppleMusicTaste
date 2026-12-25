package de.musictaste.tv.data

import de.musictaste.tv.App
import de.musictaste.tv.logic.Keys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Erfundene Bewertungen, Wiedergaben und Tags für den Übungsmodus (nur in der Debug-App erreichbar) */
object Demo {
    private val tags = listOf("Nachtfahrt" to "#8e5bff", "Sommer" to "#ff9f1a", "Gym" to "#19c37d")

    fun fill(app: App) {
        CoroutineScope(Dispatchers.IO).launch {
            val songs = ArrayList<SongRow>(); val links = ArrayList<AlbumSongRow>(); val chips = ArrayList<TagRow>()
            for ((a, album) in ALBUMS.withIndex()) for ((n, title) in WORDS.withIndex()) {
                val key = Keys.song(album.second, title)
                val rating = ((a * 7 + n * 3) % 13).takeIf { it in 1..10 }
                songs += SongRow(key, title, album.second, rating, if (rating != null) 1L else null, (a * 31 + n * 17) % 90)
                links += AlbumSongRow(Keys.album(album.second, album.first), key)
                if ((a + n) % 4 == 0) tags[(a + n) % 3].let { chips += TagRow(key, it.first, it.second, "user") }
            }
            app.store.applyImport(ImportData(songs, links, chips))
        }
    }

    private val ALBUMS = listOf(
        "Neonregen" to "Luma Vale", "Currents of Glass" to "The Paper Moons", "Tiefsee" to "Oktavia", "Violet Static" to "Mira Sol", "Wintergarten" to "Haus Nord", "Red Room Radio" to "Kilo Club",
        "Blaue Stunde" to "Oktavia", "Goldrausch" to "Jano Ferro", "Afterglow" to "Luma Vale", "Moosgrün" to "Haus Nord", "Rostrot" to "Jano Ferro", "Indigo Letters" to "Mira Sol",
    )
    private val WORDS = listOf("Let It Shine", "Nangs", "Der Moment", "Yes, I’m Changing", "Irgendwann", "Gossip", "The Less I Know", "Past Life", "Disciples", "Same Old Mistakes (feat. Mira Sol)")
}
