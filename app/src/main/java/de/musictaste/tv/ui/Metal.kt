package de.musictaste.tv.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.musictaste.tv.R
import de.musictaste.tv.logic.Chrome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.random.Random

/** Fertige Chrom-Titel. Berechnet wird jeder nur einmal. */
private object ChromeCache {
    class Line(val image: ImageBitmap, val baselinePad: Int)

    private val done = LruCache<String, List<Line>>(40)
    @Volatile private var font: Typeface? = null

    fun get(key: String): List<Line>? = done.get(key)

    /** Schriftgröße so weit verkleinern, bis der Titel in die erlaubten Zeilen passt */
    fun render(context: Context, key: String, text: String, maxPx: Float, widthPx: Int, maxLines: Int): List<Line> {
        done.get(key)?.let { return it }
        val face = font ?: context.resources.getFont(R.font.unbounded_bold).also { font = it }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; color = android.graphics.Color.WHITE }
        var size = maxPx
        var lines: List<String>
        while (true) {
            paint.textSize = size
            lines = wrap(text, paint, widthPx - size * .3f)
            if ((lines.size <= maxLines && lines.all { paint.measureText(it) <= widthPx - size * .3f }) || size < maxPx * .52f) break
            size *= .93f
        }
        if (lines.size > maxLines) lines = lines.take(maxLines - 1) + ellipsize(lines.drop(maxLines - 1).joinToString(" "), paint, widthPx - size * .3f)
        return lines.map { line(ellipsize(it, paint, widthPx - size * .3f), paint) }.also { done.put(key, it) }
    }

    private fun wrap(text: String, paint: Paint, width: Float): List<String> {
        val out = ArrayList<String>()
        for (word in text.trim().split(Regex("\\s+"))) {
            val joined = if (out.isEmpty()) word else out.last() + " " + word
            if (out.isEmpty()) out += word else if (paint.measureText(joined) <= width) out[out.lastIndex] = joined else out += word
        }
        return out.ifEmpty { listOf(" ") }
    }

    private fun ellipsize(text: String, paint: Paint, width: Float): String {
        if (paint.measureText(text) <= width) return text
        val fits = paint.breakText(text, true, width - paint.measureText("…"), null)
        return text.take(fits).trimEnd() + "…"
    }

    private fun line(text: String, paint: Paint): Line {
        val m = paint.fontMetrics
        val pad = ceil(paint.textSize * .08f).toInt() + 1
        val w = ceil(paint.measureText(text)).toInt() + 2 * pad
        val h = ceil(m.descent - m.ascent).toInt() + 2 * pad
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(mask).drawText(text, pad.toFloat(), pad - m.ascent, paint)
        val pixels = IntArray(w * h)
        mask.getPixels(pixels, 0, w, 0, 0, w, h)
        val alpha = FloatArray(w * h) { (pixels[it] ushr 24) / 255f }
        val metal = Chrome.render(alpha, w, h, paint.textSize, pad, h - pad)
        mask.setPixels(metal, 0, w, 0, 0, w, h)
        return Line(mask.asImageBitmap(), pad)
    }
}

/** Überschrift aus Chrom, mit gelegentlichem Funkeln */
@Composable
fun ChromeTitle(text: String, size: Dp, maxWidth: Dp, modifier: Modifier = Modifier, lines: Int = 1, sparkle: Boolean = true) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val sizePx = with(density) { size.toPx() }
    val widthPx = with(density) { maxWidth.roundToPx() }
    val key = "$text|$sizePx|$widthPx|$lines"
    var image by remember(key) { mutableStateOf(ChromeCache.get(key)) }
    LaunchedEffect(key) { if (image == null) image = withContext(Dispatchers.Default) { ChromeCache.render(context, key, text, sizePx, widthPx, lines) } }

    Column(modifier.semantics { heading(); contentDescription = text }) {
        val ready = image
        if (ready == null) Box(Modifier.height(size * 1.35f))
        ready?.forEachIndexed { i, line ->
            val pad = with(density) { line.baselinePad.toDp() }
            Box(Modifier.offset(x = -pad, y = -(size * .12f) * i)) {
                Image(line.image, null, Modifier.size(with(density) { line.image.width.toDp() }, with(density) { line.image.height.toDp() }))
                if (sparkle && i == 0) Sparkle(with(density) { line.image.width.toDp() }, with(density) { line.image.height.toDp() })
            }
        }
    }
}

/** Ein kleiner Lichtstern, der ab und zu irgendwo auf dem Metall aufblitzt */
@Composable
private fun Sparkle(width: Dp, height: Dp) {
    val flash = remember { Animatable(0f) }
    var at by remember { mutableStateOf(Offset(.2f, .3f)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2500, 6000))
            at = Offset(Random.nextFloat() * .9f + .05f, Random.nextFloat() * .35f + .22f)
            flash.snapTo(0f)
            flash.animateTo(1f, tween(750, easing = LinearEasing))
        }
    }
    Canvas(Modifier.size(width, height)) {
        val f = flash.value
        if (f <= 0f || f >= 1f) return@Canvas
        val strength = sin(f * Math.PI).toFloat()
        val center = Offset(this.size.width * at.x, this.size.height * at.y)
        val r = this.size.height * .34f * strength
        drawCircle(Color.White, r * .45f, center, alpha = .22f * strength)
        rotate(f * 40f, center) { drawPath(star(center, r), Color.White, alpha = strength) }
    }
}

private fun star(c: Offset, r: Float) = Path().apply {
    moveTo(c.x, c.y - r)
    quadraticTo(c.x, c.y, c.x + r, c.y); quadraticTo(c.x, c.y, c.x, c.y + r)
    quadraticTo(c.x, c.y, c.x - r, c.y); quadraticTo(c.x, c.y, c.x, c.y - r)
    close()
}
