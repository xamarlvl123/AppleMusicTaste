package de.musictaste.tv

import android.app.Application
import android.os.SystemClock
import de.musictaste.tv.data.NowPlaying
import de.musictaste.tv.data.Store
import de.musictaste.tv.logic.PlayTracker
import de.musictaste.tv.web.Apple
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Lebt so lange wie die App. Webplayer und Bewertungen gibt es genau einmal. */
class App : Application() {
    val apple by lazy { Apple() }
    val store by lazy { Store(this) }

    private val lastSongs = HashMap<String, NowPlaying>()
    val tracker = PlayTracker { key, startedAt, listenedMs -> lastSongs[key]?.let { store.addPlay(it, bootTime() + startedAt, listenedMs) } }

    private fun bootTime() = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    override fun onCreate() {
        super.onCreate()
        // Mitzählen, was wirklich gehört wird, auch wenn gerade ein anderer Bildschirm offen ist
        MainScope().launch {
            apple.playback.collect { p ->
                val song = apple.now.value
                if (song != null && song.key !in lastSongs) { lastSongs.clear(); lastSongs[song.key] = song }
                tracker.observe(song?.key, p.positionMs, p.durationMs, p.playing, p.at)
            }
        }
    }
}
