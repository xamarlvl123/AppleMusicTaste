package de.musictaste.tv.logic

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Der Chrom-Look der MusicTaste-Überschriften, Pixel für Pixel gerechnet.
 *
 * Welches Problem löst das? In MusicTaste macht das ein SVG-Filter im Browser (ChromeText.tsx). Android kennt keine
 * SVG-Filter. Darum steht hier dieselbe Rezeptur als normale Rechnung: Aus der Form der Buchstaben wird ein Relief,
 * das von oben beleuchtet wird. Eine Glanzkurve macht aus dem sanften Relief die harten Spiegelungen von Metall.
 * Das Ergebnis ist ein fertiges Bild, das nur einmal je Überschrift berechnet wird.
 */
object Chrome {
    private const val PSD_FONT_PX = 570f

    private val GROUP = curve(2, 0, 15, 53, 75, 109, 89, 145, 96, 80, 139, 55, 190, 52, 196, 36, 238, 30, 255, 0)
    private val GAUSS = curve(0, 0, 32, 7, 64, 38, 96, 101, 128, 166, 159, 209, 191, 235, 223, 248, 255, 255)
    private val WAVE = curve(2, 254, 43, 240, 73, 211, 100, 121, 133, 40, 144, 176, 157, 226, 181, 77, 213, 226, 232, 93, 255, 0)
    private val GLOSS = curve(2, 0, 15, 53, 23, 117, 51, 201, 87, 155, 125, 56, 160, 157, 211, 152, 222, 102, 255, 0)
    private val RIM = curve(0, 0, 33, 152, 102, 191, 126, 242, 143, 202, 248, 47, 255, 0)
    private val PILLOW = curve(0, 0, 23, 253, 69, 192, 209, 8, 213, 253, 255, 253)
    private val RING = curve(0, 255, 66, 255, 70, 124, 94, 24, 122, 128, 155, 29, 170, 6, 181, 115, 190, 255, 255, 255)
    private val GLOW = arrayOf(
        floatArrayOf(.494f, 255f, 255f, 255f), floatArrayOf(.642f, 255f, 255f, 255f), floatArrayOf(.682f, 173f, 194f, 204f),
        floatArrayOf(.722f, 217f, 236f, 255f), floatArrayOf(.767f, 217f, 242f, 255f), floatArrayOf(.925f, 163f, 184f, 204f),
        floatArrayOf(.97f, 122f, 138f, 153f), floatArrayOf(1f, 143f, 173f, 204f),
    )
    private val GLOW_ALPHA = arrayOf(floatArrayOf(0f, 0f), floatArrayOf(.425f, 0f), floatArrayOf(.459f, 1f), floatArrayOf(.995f, 1f), floatArrayOf(1f, 0f))
    private val CONTRAST = floatArrayOf(0f, .04f, .16f, .38f, .62f, .86f, 1f)

    private enum class Mode { NORMAL, SCREEN, MULTIPLY, DODGE, BURN, ADD }

    private class Bevel(
        val size: Float, val curve: FloatArray, val depth: Float = 6f, val angle: Float = 90f, val altitude: Float = 30f,
        val light: Pair<Mode, Float>? = null, val shade: Pair<Mode, Float>? = null,
    )

    private val UNDER_GLOW = Bevel(23f, GROUP, light = Mode.SCREEN to .5f, shade = Mode.MULTIPLY to .5f)
    private val OVER_GLOW = listOf(
        Bevel(48f, GAUSS, light = Mode.DODGE to .1f, shade = Mode.BURN to .1f),
        Bevel(48f, WAVE, light = Mode.DODGE to .08f, shade = Mode.BURN to .1f),
        Bevel(16f, GLOSS, depth = 3.24f, light = Mode.NORMAL to 1f),
        Bevel(21f, RIM, depth = 4.9f, shade = Mode.MULTIPLY to .4f),
        Bevel(18f, GLOSS, angle = 180f, light = Mode.DODGE to .81f),
        Bevel(14.5f, PILLOW, angle = -80f, altitude = 32f, light = Mode.ADD to .78f),
    )

    /**
     * @param alpha Deckkraft der Buchstaben (0…1), zeilenweise, mit etwas Rand rundherum
     * @param top erste Zeile der Schriftzeile, @param bottom letzte: dazwischen läuft der Grundverlauf
     * @return fertiges Bild als ARGB (nicht vormultipliziert)
     */
    fun render(alpha: FloatArray, w: Int, h: Int, fontPx: Float, top: Int, bottom: Int): IntArray {
        val k = fontPx / PSD_FONT_PX
        val n = w * h
        val r = FloatArray(n); val g = FloatArray(n); val b = FloatArray(n)
        for (y in 0 until h) {
            val v = baseGradient((y - top).toFloat() / max(1, bottom - top))
            for (i in y * w until (y + 1) * w) { r[i] = v; g[i] = v; b[i] = v }
        }
        applyBevel(UNDER_GLOW, alpha, w, h, k, r, g, b)
        applyInnerGlow(alpha, w, h, k, r, g, b)
        for (layer in OVER_GLOW) applyBevel(layer, alpha, w, h, k, r, g, b)

        val lift = min(.46f, max(.24f, .46f - (fontPx - 34f) * .006f))
        val face = FloatArray(CONTRAST.size) { lift + (1 - lift) * CONTRAST[it].pow(1 - lift * .5f) }

        // dünner Chromrand außen um die Buchstaben
        val radius = 8f * k
        val ring = dilate(alpha, w, h, radius * .75f)
        val ringLight = lighting(blur(ring, w, h, max(.3f, radius * .35f)), w, h, radius * .6f, 90f, 30f)

        val out = IntArray(n)
        for (i in 0 until n) {
            val a = alpha[i]
            val ra = ring[i] * (1 - a)
            val sum = a + ra
            if (sum <= .003f) continue
            val rim = sample(RING, ringLight[i]) * .55f
            fun mix(c: Float) = ((table(face, c) * a + rim * ra) / sum * 255f).roundToInt().coerceIn(0, 255)
            out[i] = ((sum * 255f).roundToInt().coerceIn(0, 255) shl 24) or (mix(r[i]) shl 16) or (mix(g[i]) shl 8) or mix(b[i])
        }
        return out
    }

    /** Grau → fast Weiß → Grau, wie die Titel in MusicTaste */
    private fun baseGradient(t: Float): Float = when {
        t <= .12f -> .4f
        t <= .5f -> .4f + (t - .12f) / .38f * .578f
        t <= .88f -> .978f - (t - .5f) / .38f * .57f
        else -> .408f
    }

    private fun applyBevel(bevel: Bevel, alpha: FloatArray, w: Int, h: Int, k: Float, r: FloatArray, g: FloatArray, b: FloatArray) {
        val size = bevel.size * k
        val height = blur(alpha, w, h, max(.35f, size * .6f))
        val lit = lighting(height, w, h, size * min(bevel.depth, 6f) * .3f, bevel.angle, bevel.altitude)
        for (i in alpha.indices) {
            if (alpha[i] <= 0f) continue
            val c = sample(bevel.curve, lit[i])
            // Heller als flach = Licht, dunkler = Schatten
            bevel.light?.let { (mode, op) -> val a = (2 * c - 1).coerceIn(0f, 1f) * op; if (a > 0) paint(mode, 1f, a, i, r, g, b) }
            bevel.shade?.let { (mode, op) -> val a = (1 - 2 * c).coerceIn(0f, 1f) * op; if (a > 0) paint(mode, 0f, a, i, r, g, b) }
        }
    }

    private fun paint(mode: Mode, white: Float, a: Float, i: Int, r: FloatArray, g: FloatArray, b: FloatArray) {
        r[i] = blend(mode, r[i], white, a); g[i] = blend(mode, g[i], white, a); b[i] = blend(mode, b[i], white, a)
    }

    private fun blend(mode: Mode, below: Float, over: Float, a: Float): Float {
        val mixed = when (mode) {
            Mode.NORMAL -> over
            Mode.SCREEN -> below + over - below * over
            Mode.MULTIPLY -> below * over
            Mode.DODGE -> if (below <= 0f) 0f else if (over >= 1f) 1f else min(1f, below / (1 - over))
            Mode.BURN -> if (below >= 1f) 1f else if (over <= 0f) 0f else 1 - min(1f, (1 - below) / over)
            Mode.ADD -> return min(1f, below + over * a)
        }
        return below + (mixed - below) * a
    }

    private fun applyInnerGlow(alpha: FloatArray, w: Int, h: Int, k: Float, r: FloatArray, g: FloatArray, b: FloatArray) {
        val outside = blur(FloatArray(alpha.size) { 1 - alpha[it] }, w, h, 38 * k)
        for (i in alpha.indices) {
            if (alpha[i] <= 0f) continue
            val v = min(1f, outside[i] * 2)
            val a = stops(GLOW_ALPHA, v, 1)
            if (a <= 0f) continue
            r[i] = exclude(r[i], stops(GLOW, v, 1) / 255f, a)
            g[i] = exclude(g[i], stops(GLOW, v, 2) / 255f, a)
            b[i] = exclude(b[i], stops(GLOW, v, 3) / 255f, a)
        }
    }

    private fun exclude(below: Float, over: Float, a: Float) = below + ((below + over - 2 * below * over) - below) * a

    /** Licht auf einem Relief (wie feDiffuseLighting): Sobel-Steigung → Normale → Winkel zum Licht */
    private fun lighting(hgt: FloatArray, w: Int, h: Int, scale: Float, angle: Float, altitude: Float): FloatArray {
        val az = (360 - angle) * PI.toFloat() / 180f
        val el = altitude * PI.toFloat() / 180f
        val lx = cos(az) * cos(el); val ly = sin(az) * cos(el); val lz = sin(el)
        val out = FloatArray(hgt.size)
        for (y in 0 until h) {
            val y0 = max(0, y - 1) * w; val y1 = y * w; val y2 = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val x0 = max(0, x - 1); val x2 = min(w - 1, x + 1)
                val nx = -scale * .25f * ((hgt[y0 + x2] + 2 * hgt[y1 + x2] + hgt[y2 + x2]) - (hgt[y0 + x0] + 2 * hgt[y1 + x0] + hgt[y2 + x0]))
                val ny = -scale * .25f * ((hgt[y2 + x0] + 2 * hgt[y2 + x] + hgt[y2 + x2]) - (hgt[y0 + x0] + 2 * hgt[y0 + x] + hgt[y0 + x2]))
                out[y1 + x] = ((nx * lx + ny * ly + lz) / sqrt(nx * nx + ny * ny + 1)).coerceIn(0f, 1f)
            }
        }
        return out
    }

    /** Weichzeichnen: drei schnelle Kasten-Durchgänge ergeben fast genau eine Gauß-Glocke. */
    private fun blur(src: FloatArray, w: Int, h: Int, sigma: Float): FloatArray {
        if (sigma < 1f) return smallBlur(src, w, h, sigma)
        val box = max(1, ((sqrt(4 * sigma * sigma + 1) - 1) / 2).roundToInt())
        var a = src.copyOf(); var t = FloatArray(src.size)
        repeat(3) {
            for (y in 0 until h) slide(a, t, y * w, 1, w, box)
            for (x in 0 until w) slide(t, a, x, w, h, box)
        }
        return a
    }

    private fun slide(src: FloatArray, dst: FloatArray, start: Int, step: Int, len: Int, rad: Int) {
        val norm = 1f / (2 * rad + 1)
        var sum = 0f
        for (j in -rad..rad) sum += src[start + j.coerceIn(0, len - 1) * step]
        for (j in 0 until len) {
            dst[start + j * step] = sum * norm
            sum += src[start + min(len - 1, j + rad + 1) * step] - src[start + max(0, j - rad) * step]
        }
    }

    private fun smallBlur(src: FloatArray, w: Int, h: Int, sigma: Float): FloatArray {
        val side = kotlin.math.exp(-1f / (2 * sigma * sigma))
        val mid = 1f / (1 + 2 * side); val s = side * mid
        val t = FloatArray(src.size); val out = FloatArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            t[i] = src[i] * mid + (src[y * w + max(0, x - 1)] + src[y * w + min(w - 1, x + 1)]) * s
        }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            out[i] = t[i] * mid + (t[max(0, y - 1) * w + x] + t[min(h - 1, y + 1) * w + x]) * s
        }
        return out
    }

    /** Form um [radius] Pixel dicker machen (Bruchteile werden anteilig gemischt). */
    private fun dilate(src: FloatArray, w: Int, h: Int, radius: Float): FloatArray {
        val whole = radius.toInt(); val part = radius - whole
        var cur = src
        repeat(whole) { cur = grow(cur, w, h) }
        if (part <= .01f) return cur
        val next = grow(cur, w, h)
        return FloatArray(src.size) { cur[it] + (next[it] - cur[it]) * part }
    }

    private fun grow(src: FloatArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0f
            for (yy in max(0, y - 1)..min(h - 1, y + 1)) for (xx in max(0, x - 1)..min(w - 1, x + 1)) m = max(m, src[yy * w + xx])
            out[y * w + x] = m
        }
        return out
    }

    /** Punkte einer Glanzkurve (0–255) → fertige Tabelle mit 256 Werten */
    private fun curve(vararg p: Int): FloatArray = FloatArray(256) { x ->
        var j = 0
        while (j + 3 < p.size && p[j + 2] < x) j += 2
        if (x <= p[0]) p[1] / 255f
        else if (j + 3 >= p.size) p[p.size - 1] / 255f
        else (p[j + 1] + (p[j + 3] - p[j + 1]) * (x - p[j]).toFloat() / abs(p[j + 2] - p[j])) / 255f
    }

    private fun sample(t: FloatArray, v: Float) = t[(v * 255f).roundToInt().coerceIn(0, 255)]

    private fun table(t: FloatArray, v: Float): Float {
        val x = v.coerceIn(0f, 1f) * (t.size - 1)
        val i = min(t.size - 2, x.toInt())
        return t[i] + (t[i + 1] - t[i]) * (x - i)
    }

    private fun stops(s: Array<FloatArray>, x: Float, idx: Int): Float {
        if (x <= s[0][0]) return s[0][idx]
        for (i in 1 until s.size) if (x <= s[i][0]) {
            val a = s[i - 1]; val c = s[i]
            return a[idx] + (c[idx] - a[idx]) * (x - a[0]) / (c[0] - a[0])
        }
        return s.last()[idx]
    }
}
