package de.musictaste.tv.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun `Song-Schluessel sind dieselben wie in MusicTaste`() {
        assertEquals("cafe del mar", Keys.normalizeTitle("Café del Mar"))
        assertEquals("feat of clay", Keys.normalizeTitle("Feat of Clay"))
        assertEquals("beyonce and jay", Keys.normalizeTitle("Beyoncé & Jay (feat. X) - 2011 Remaster"))
        assertEquals("tame impala|let it happen", Keys.song("Tame Impala", "Let It Happen"))
        assertEquals("weeknd|starboy", Keys.song("The Weeknd, Daft Punk", "Starboy (feat. Daft Punk)"))
        assertEquals("simon and garfunkel|the boxer", Keys.song("Simon & Garfunkel", "The Boxer"))
    }

    @Test fun `andere Schriften behalten einen eigenen Schluessel`() {
        val a = Keys.song("뉴진스", "한찬"); val b = Keys.song("뉴진스", "가까이")
        assertTrue(Keys.isUsable(a)); assertNotEquals(a, b)
        assertFalse(Keys.isUsable("|")); assertFalse(Keys.isUsable("abba|"))
    }

    @Test fun `Album-Ausgaben gehoeren zusammen`() {
        assertEquals(Keys.album("A\$AP Rocky", "LONG.LIVE.A\$AP"), Keys.album("A\$AP Rocky", "LONG.LIVE.A\$AP (Deluxe Version)"))
        assertEquals(Keys.album("Jungle", "Volcano"), Keys.album("Jungle", "Volcano - EP"))
        assertNotEquals(Keys.album("Weezer", "Weezer (Blue Album)"), Keys.album("Weezer", "Weezer (Green Album)"))
    }

    @Test fun `Farben nach Vorgabe`() {
        val want = listOf("RED", "RED", "ORANGE", "YELLOW", "BLUE", "BLUE", "BLUE", "GREEN", "GREEN", "GOLD")
        assertEquals(want, (1..10).map { Rating.color(it).name })
        assertEquals(RatingColor.NONE, Rating.color(null as Int?))
        assertEquals(RatingColor.GREEN, Rating.color(8.4))
    }

    @Test fun `Albumschnitt zaehlt nur bewertete Songs`() {
        assertNull(Rating.average(listOf(null, null)))
        assertEquals(8.3, Rating.average(listOf(10, null, 8, 7))!!, .001)
        assertEquals("8,3", Rating.format(8.3)); assertEquals("9", Rating.format(9.0)); assertEquals("–", Rating.format(null))
    }

    @Test fun `eine Wiedergabe zaehlt erst nach 30 Sekunden und nur einmal`() {
        val plays = mutableListOf<String>()
        val t = PlayTracker { key, _, _ -> plays += key }
        for (s in 0..29) t.observe("a", s * 1000L, 200_000, true, s * 1000L)
        assertTrue(plays.isEmpty())
        for (s in 30..90) t.observe("a", s * 1000L, 200_000, true, s * 1000L)
        assertEquals(listOf("a"), plays)
        assertEquals(90_000L, t.longestMs)
        // Wiederholen = neue Wiedergabe
        for (s in 0..40) t.observe("a", s * 1000L, 200_000, true, 100_000 + s * 1000L)
        assertEquals(listOf("a", "a"), plays)
    }

    @Test fun `Spulen und Pause sind keine Hoerzeit`() {
        val plays = mutableListOf<String>()
        val t = PlayTracker { key, _, _ -> plays += key }
        t.observe("a", 0, 200_000, true, 0)
        t.observe("a", 100_000, 200_000, true, 1_000)
        t.observe("a", 101_000, 200_000, false, 2_000)
        t.observe("a", 101_000, 200_000, false, 90_000)
        t.observe("b", 0, 200_000, true, 91_000)
        assertTrue(plays.isEmpty())
    }

    @Test fun `Chrom hat helle und dunkle Stellen und bleibt in der Form`() {
        val w = 60; val h = 60
        val a = FloatArray(w * h) { i -> if (i % w in 15..44 && i / w in 15..44) 1f else 0f }
        val px = Chrome.render(a, w, h, 80f, 10, 50)
        assertEquals(0, px[0])
        val gray = (0 until w * h).filter { a[it] == 1f }.map { px[it] and 0xff }
        assertTrue("zu wenig Kontrast", gray.max() - gray.min() > 80)
        assertTrue((0 until w * h).filter { a[it] == 1f }.all { px[it] ushr 24 == 255 })
    }
}
