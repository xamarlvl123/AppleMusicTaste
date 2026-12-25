package de.musictaste.tv.web

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import de.musictaste.tv.App
import de.musictaste.tv.MainActivity
import de.musictaste.tv.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Sagt Fire OS: „Hier läuft Musik.“
 *
 * Welches Problem löst das? Ohne diesen Dienst würde Fire OS die App im Hintergrund irgendwann schließen, und die
 * Play/Pause-Taste würde außerhalb der App nichts tun.
 */
class PlayerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSession
    private val apple get() = (application as App).apple

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        session = MediaSession(this, "MusicTaste").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = apple.resume()
                override fun onPause() = apple.pause()
                override fun onSkipToNext() = apple.next()
                override fun onSkipToPrevious() = apple.prev()
                override fun onSeekTo(pos: Long) = apple.seek(pos)
            })
            setSessionActivity(openApp())
            isActive = true
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Wiedergabe", NotificationManager.IMPORTANCE_LOW))
        val note = notification("MusicTaste TV", "")
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(1, note)

        scope.launch {
            var shown = ""
            combine(apple.now, apple.playback) { now, playback -> now to playback }.collect { (now, playback) ->
                if (now == null) { if (shown.isNotEmpty()) stopSelf(); return@collect }
                if (shown != now.id) {
                    shown = now.id
                    session.setMetadata(
                        MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, now.title).putString(MediaMetadata.METADATA_KEY_ARTIST, now.artist)
                            .putString(MediaMetadata.METADATA_KEY_ALBUM, now.album).putLong(MediaMetadata.METADATA_KEY_DURATION, playback.durationMs).build(),
                    )
                    getSystemService(NotificationManager::class.java).notify(1, notification(now.title, now.artist))
                }
                val state = when { playback.playing -> PlaybackState.STATE_PLAYING; playback.loading -> PlaybackState.STATE_BUFFERING; else -> PlaybackState.STATE_PAUSED }
                session.setPlaybackState(
                    PlaybackState.Builder().setState(state, playback.positionMs, if (playback.playing) 1f else 0f).setActions(
                        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO,
                    ).build(),
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY

    override fun onDestroy() {
        scope.cancel()
        session.release()
        super.onDestroy()
    }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun notification(title: String, text: String): Notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentText(text).setContentIntent(openApp()).setOngoing(true)
        .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken)).build()

    companion object {
        private const val CHANNEL = "wiedergabe"
        fun start(context: Context) { context.startForegroundService(Intent(context, PlayerService::class.java)) }
    }
}
