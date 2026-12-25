package de.musictaste.tv

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import de.musictaste.tv.logic.Keys

/** Bedient die ganze App nur mit den Tasten der Fernbedienung und legt nebenbei Bilder unter build/bilder ab. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-land-television-xhdpi", shadows = [FakePlayer::class])
class RemoteTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<App>()
    private lateinit var activity: MainActivity

    private fun open(): ActivityScenario<MainActivity> {
        FakePlayer.calls.clear()
        val intent = Intent(app, MainActivity::class.java).putExtra("demo", true)
        return ActivityScenario.launch<MainActivity>(intent).onActivity { activity = it }.also { settle(1500) }
    }

    /** Uhr weiterdrehen und auf Hintergrundarbeit (Bilder, Datenbank, Chromtitel) warten */
    private fun settle(ms: Long = 700) {
        repeat(6) {
            Thread.sleep(40)
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(ms / 6)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun press(vararg keys: Int, long: Boolean = false) = keys.forEach { key ->
        compose.runOnUiThread {
            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            if (long) for (n in 1..3) activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, n))
        }
        settle(200)
        compose.runOnUiThread { activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)) }
        settle(400)
    }

    private fun shot(name: String) {
        settle(1500)
        val file = File("build/bilder/$name.png").apply { parentFile!!.mkdirs() }
        val view = activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun sees(text: String) = assertTrue("„$text“ ist nicht zu sehen", compose.onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true)).fetchSemanticsNodes().isNotEmpty())
    private fun called(name: String) = FakePlayer.calls.any { it.startsWith("$name ") }

    @Test fun `alle Bildschirme mit der Fernbedienung`() {
        compose.mainClock.autoAdvance = false
        FakePlayer.signedIn = true
        open()
        sees("Zuletzt gehört"); shot("01-start")
        press(DOWN); shot("02-karte")
        press(RIGHT, RIGHT, DOWN); sees("Meine Playlists"); shot("03-playlists")
        press(DOWN); shot("04-alben")
        press(BACK); shot("05-oben")
        press(RIGHT); sees("Mediathek"); shot("06-mediathek")
        press(DOWN, DOWN, DOWN, RIGHT); shot("07-raster")
        press(OK); sees("Abspielen"); sees("Der Moment"); shot("08-album")
        press(RIGHT, RIGHT, RIGHT); press(DOWN, DOWN); shot("09-song")
        press(OK, long = true); sees("Song bewerten"); shot("10-bewerten")
        // Zeile 3 hat eine 2: fünfmal nach rechts ergibt 7
        repeat(5) { press(RIGHT) }; press(OK)
        assertEquals(7, app.store.taste.value.song(Keys.song("Kilo Club", "Der Moment")).rating)
        press(OK); assertTrue("Song 3 wird abgespielt", FakePlayer.calls.any { it.startsWith("play ") && "\"index\":2" in it })
        press(MENU); sees("Song bewerten")
        repeat(10) { press(RIGHT) }; shot("11-zehn"); press(OK)
        assertEquals(10, app.store.taste.value.song(app.apple.now.value!!.key).rating)
        shot("12-album-gold")
        press(LEFT); press(OK); sees("Album bewerten"); press(RIGHT, RIGHT, RIGHT, RIGHT); press(OK)
        app.store.taste.value.album(Keys.album("Kilo Club", "Red Room Radio")).let { assertTrue(it.manual); assertEquals(4.0, it.value!!, 0.0) }
        press(OK); press(LEFT, LEFT, LEFT, LEFT); press(OK)
        assertEquals(false, app.store.taste.value.album(Keys.album("Kilo Club", "Red Room Radio")).manual)
        press(BACK); shot("13-zurueck-im-raster")
        press(BACK); press(RIGHT); shot("14-reiter-laeuft")
        press(OK); shot("15-player")
        press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); assertTrue(called("toggle")); shot("16-pause")
        press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); press(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD); assertTrue(called("next"))
        press(RIGHT, RIGHT, RIGHT); press(OK); shot("17-songtext")
        press(UP); shot("18-spulen")
        press(BACK); press(BACK); press(RIGHT, RIGHT, RIGHT); sees("Techniktest"); shot("19-einstellungen")
        press(DOWN); press(OK); sees("MusicTaste übernehmen"); shot("20-uebernehmen")
    }

    @Test fun `ohne Anmeldung kommt der Anmeldebildschirm`() {
        compose.mainClock.autoAdvance = false
        FakePlayer.signedIn = false
        open()
        sees("Bei Apple anmelden"); shot("30-anmelden")
        press(OK); assertTrue(called("signIn")); assertTrue(app.apple.site.value)
        press(BACK); assertEquals(false, app.apple.site.value)
    }

    private companion object {
        const val UP = KeyEvent.KEYCODE_DPAD_UP; const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
        const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT; const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
        const val OK = KeyEvent.KEYCODE_DPAD_CENTER; const val BACK = KeyEvent.KEYCODE_BACK; const val MENU = KeyEvent.KEYCODE_MENU
    }
}
