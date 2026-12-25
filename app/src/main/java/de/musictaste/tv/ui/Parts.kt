package de.musictaste.tv.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import de.musictaste.tv.data.SongInfo
import de.musictaste.tv.data.Tag
import de.musictaste.tv.logic.Rating
import de.musictaste.tv.logic.RatingColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Cover(url: String, size: Dp, radius: Dp = 12.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(radius)).background(C.glass), contentAlignment = Alignment.Center) {
        Symbol(Icon.NOTE, size * .34f, C.dim)
        if (url.isNotEmpty()) {
            val context = LocalContext.current
            val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(200).build() }
            AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** Runder, leicht schräger Bewertungs-Sticker wie in MusicTaste */
@Composable
fun Sticker(value: Double?, size: Dp = 34.dp, modifier: Modifier = Modifier, label: String = Rating.format(value)) {
    val color = Rating.color(value)
    val ink = when (color) { RatingColor.BLUE, RatingColor.RED -> Color.White; RatingColor.NONE -> C.sub; else -> C.ink }
    Box(
        modifier.size(size).drawBehind {
            val r = this.size.minDimension / 2
            if (color == RatingColor.GOLD) drawCircle(Brush.radialGradient(listOf(C.gold.copy(alpha = .55f), Color.Transparent), radius = r * 1.75f), r * 1.75f)
            else drawCircle(Color.Black, r, center + Offset(0f, r * .14f), alpha = .4f)
            if (color == RatingColor.GOLD) drawCircle(Color.White, r * 1.1f)
            drawCircle(color.fill, r)
            if (color == RatingColor.NONE) drawCircle(Color.White, r - 1f, alpha = .28f, style = Stroke(2f))
        }.graphicsLayer { rotationZ = -12f }.semantics { contentDescription = if (value == null) "nicht bewertet" else "Bewertung $label" },
        contentAlignment = Alignment.Center,
    ) { T(label, (size.value * if (label.length > 2) .44f else .54f).sp, ink, FontWeight.Bold, family = Heros) }
}

@Composable
fun TagChip(tag: Tag) {
    val color = remember(tag.color) { runCatching { Color(android.graphics.Color.parseColor(tag.color)) }.getOrDefault(C.accent) }
    Row(
        Modifier.clip(CircleShape).background(color.copy(alpha = .22f)).padding(horizontal = 9.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        T(tag.name, 12.sp, C.text, FontWeight.SemiBold)
    }
}

fun plays(n: Int) = if (n == 1) "1-mal gehört" else "%,d-mal gehört".format(java.util.Locale.GERMAN, n)

/** Was MusicTaste über den Song weiß: Bewertung, Wiedergaben, Tags */
@Composable
fun SongFacts(info: SongInfo, modifier: Modifier = Modifier, maxTags: Int = 3) {
    Row(modifier.height(34.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Sticker(info.rating?.toDouble(), 30.dp)
        if (info.plays > 0) T(plays(info.plays), 14.sp, C.sub, FontWeight.SemiBold)
        info.tags.take(maxTags).forEach { TagChip(it) }
    }
}

/** Weißer Knopf im Fokus, sonst durchscheinend: die Apple-TV-Form, mit Chromrahmen */
@Composable
fun PillButton(text: String, focusKey: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Icon? = null, height: Dp = 44.dp) {
    Press(focusKey, onClick, modifier.height(height), radius = 100.dp, label = text, align = Alignment.Center) { focused ->
        Row(
            Modifier.height(height).background(if (focused) Color.White else C.glass, CircleShape).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (focused) Color.Black else C.text
            if (icon != null) Symbol(icon, 17.dp, ink)
            T(text, 16.sp, ink, FontWeight.SemiBold)
        }
    }
}

@Composable
fun RoundButton(icon: Icon, label: String, focusKey: String, onClick: () -> Unit, size: Dp = 44.dp, active: Boolean = false, badge: String? = null) {
    Press(focusKey, onClick, Modifier.size(size), radius = 100.dp, lift = 1.12f, label = label, align = Alignment.Center) { focused ->
        Box(Modifier.fillMaxSize().background(if (focused) Color.White else if (active) C.glass else Color.Transparent, CircleShape))
        Symbol(icon, size * .48f, if (focused) Color.Black else if (active) C.accent else C.text)
        if (badge != null) T(badge, 10.sp, if (focused) Color.Black else C.accent, FontWeight.ExtraBold, Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 8.dp))
    }
}

// ---------- Hintergrund ----------

/** Winzige, weichgezeichnete Fassung des Covers. Auf Bildschirmgröße gezogen ergibt das die Farbwolken von Apple Music. */
private object SoftCovers {
    private val cache = android.util.LruCache<String, ImageBitmap>(24)

    suspend fun load(context: android.content.Context, url: String): ImageBitmap? {
        cache.get(url)?.let { return it }
        val request = ImageRequest.Builder(context).data(url).size(120).allowHardware(false).build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
        return withContext(Dispatchers.Default) {
            val small = Bitmap.createScaledBitmap(result.image.toBitmap(), SIZE, SIZE, true).copy(Bitmap.Config.ARGB_8888, true)
            val px = IntArray(SIZE * SIZE)
            small.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
            repeat(3) { blur(px, 1, SIZE); blur(px, SIZE, 1) }
            small.setPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
            small.asImageBitmap()
        }.also { cache.put(url, it) }
    }

    /** Mittelwert über die Nachbarn, einmal je Richtung. Dreimal hintereinander sieht das wie echte Unschärfe aus. */
    private fun blur(px: IntArray, step: Int, line: Int) {
        val row = IntArray(SIZE)
        for (l in 0 until SIZE) {
            for (i in 0 until SIZE) {
                var r = 0; var g = 0; var b = 0
                for (d in -RADIUS..RADIUS) {
                    val c = px[l * line + (i + d).coerceIn(0, SIZE - 1) * step]
                    r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255
                }
                val n = 2 * RADIUS + 1
                row[i] = (255 shl 24) or (r / n shl 16) or (g / n shl 8) or b / n
            }
            for (i in 0 until SIZE) px[l * line + i * step] = row[i]
        }
    }

    private const val SIZE = 32
    private const val RADIUS = 4
}

/** @param veil wie stark abgedunkelt wird, damit Schrift lesbar bleibt */
@Composable
fun CoverBackdrop(url: String, veil: Float) {
    val context = LocalContext.current
    var soft by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) { if (url.isNotEmpty()) SoftCovers.load(context, url)?.let { soft = it } }
    Box(Modifier.fillMaxSize().background(C.bg)) {
        Crossfade(soft, animationSpec = tween(900), label = "Hintergrund") { image ->
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.High)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = veil * .85f), Color.Black.copy(alpha = veil)))))
    }
}

/** Dunkler MusicTaste-Grund mit zwei Lichtflecken. Einer nimmt die Farbe des Covers unter dem Fokus an. */
@Composable
fun GlowBackdrop(color: String) {
    val glow by animateColorAsState((coverColor(color) ?: C.accent).deep(.3f), tween(700), label = "Schein")
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(C.bg)
            drawRect(Brush.radialGradient(listOf(glow.copy(alpha = .75f), Color.Transparent), Offset(size.width * .82f, size.height * .06f), size.width * .62f))
            drawRect(Brush.radialGradient(listOf(Color(0x66402A8F), Color.Transparent), Offset(size.width * .06f, size.height), size.width * .55f))
        },
    )
}
