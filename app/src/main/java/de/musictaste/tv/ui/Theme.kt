package de.musictaste.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.musictaste.tv.R
import de.musictaste.tv.logic.RatingColor

/** Farben aus MusicTaste (styles.css) */
object C {
    val bg = Color(0xFF0C0A18)
    val text = Color(0xFFF3F1FA)
    val sub = Color(0xB3F3F1FA)
    val dim = Color(0x80F3F1FA)
    val glass = Color(0x24FFFFFF)
    val panel = Color(0x12FFFFFF)
    val accent = Color(0xFFFF2E93)
    val ink = Color(0xFF10142E)
    val gold = Color(0xFFFFD23F)
    val green = Color(0xFF2EE59D)
    val blue = Color(0xFF4D8DFF)
    val yellow = Color(0xFFFFE14D)
    val orange = Color(0xFFFF9A2E)
    val red = Color(0xFFFF4D5E)
}

val RatingColor.fill: Color
    get() = when (this) {
        RatingColor.GOLD -> C.gold
        RatingColor.GREEN -> C.green
        RatingColor.BLUE -> C.blue
        RatingColor.YELLOW -> C.yellow
        RatingColor.ORANGE -> C.orange
        RatingColor.RED -> C.red
        RatingColor.NONE -> Color.Black
    }

/** Farbe eines Songtitels: unbewertet bleibt normal. Etwas aufgehellt, damit auch Blau und Rot gut lesbar sind. */
val RatingColor.text: Color
    get() = when (this) {
        RatingColor.NONE -> C.text
        RatingColor.BLUE, RatingColor.RED -> lerp(fill, Color.White, .28f)
        else -> fill
    }

/** Apple liefert Coverfarben als „a3235f“. */
fun coverColor(hex: String): Color? = hex.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

/** Dunkle, satte Fassung der Coverfarbe: weiße Schrift bleibt darauf immer lesbar. */
fun Color.deep(maxLight: Float = .34f): Color {
    val light = .2126f * red + .7152f * green + .0722f * blue
    val k = if (light > maxLight) maxLight / light else 1f
    return Color(red * k, green * k, blue * k)
}

val Inter = FontFamily(Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_semibold, FontWeight.SemiBold), Font(R.font.inter_extrabold, FontWeight.ExtraBold))
val Heros = FontFamily(Font(R.font.heros_condensed_bold, FontWeight.Bold))

@Composable
fun T(
    text: String, size: TextUnit = 16.sp, color: Color = C.text, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier,
    lines: Int = 1, align: TextAlign = TextAlign.Start, family: FontFamily = Inter, lineHeight: TextUnit = TextUnit.Unspecified,
) = BasicText(
    text, modifier, maxLines = lines, overflow = TextOverflow.Ellipsis,
    style = TextStyle(color = color, fontSize = size, fontWeight = weight, fontFamily = family, textAlign = align, lineHeight = lineHeight),
)

/** Symbole als kleine Zeichnungen in einem 24er-Raster */
enum class Icon(val path: String, val stroke: Boolean = false) {
    PLAY("M7 4.2c0-1 1.1-1.6 1.9-1.1l11 7c.8.5.8 1.7 0 2.2l-11 7c-.8.5-1.9 0-1.9-1.1z"),
    PAUSE("M6.5 4h2.5a1.2 1.2 0 0 1 1.2 1.2v13.6a1.2 1.2 0 0 1-1.2 1.2h-2.5a1.2 1.2 0 0 1-1.2-1.2v-13.6a1.2 1.2 0 0 1 1.2-1.2zM15 4h2.5a1.2 1.2 0 0 1 1.2 1.2v13.6a1.2 1.2 0 0 1-1.2 1.2h-2.5a1.2 1.2 0 0 1-1.2-1.2v-13.6a1.2 1.2 0 0 1 1.2-1.2z"),
    NEXT("M2 6.6c0-.9 1-1.5 1.8-1l8.2 5v-4c0-.9 1-1.5 1.8-1l8.6 5.3c.8.5.8 1.6 0 2.1l-8.6 5.4c-.8.5-1.8-.1-1.8-1v-4l-8.2 5c-.8.5-1.8-.1-1.8-1z"),
    PREV("M22 6.6c0-.9-1-1.5-1.8-1l-8.2 5v-4c0-.9-1-1.5-1.8-1l-8.6 5.3c-.8.5-.8 1.6 0 2.1l8.6 5.4c.8.5 1.8-.1 1.8-1v-4l8.2 5c.8.5 1.8-.1 1.8-1z"),
    SHUFFLE("M2 7h3.5c5.5 0 6.5 10 12 10h4M2 17h3.5c2 0 3.2-1.3 4.2-3M12.8 9.6c1.1-1.5 2.4-2.6 4.7-2.6h4M18.5 4l3 3-3 3M18.5 14l3 3-3 3", true),
    REPEAT("M4 11v-1a4 4 0 0 1 4-4h12M17 3l3 3-3 3M20 13v1a4 4 0 0 1-4 4h-12M7 21l-3-3 3-3", true),
    LYRICS("M5 4h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-7l-4.5 4v-4h-2.5a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2zM8 9h8M8 12.5h5", true),
    STAR("M12 2.6l2.9 6 6.5.9-4.7 4.6 1.1 6.5-5.8-3.1-5.8 3.1 1.1-6.5-4.7-4.6 6.5-.9z"),
    NOTE("M9 18.2v-12.4l10.5-2.3v12.4M9 18.2a3 2.4 0 1 1-6 0 3 2.4 0 1 1 6 0zM19.5 15.9a3 2.4 0 1 1-6 0 3 2.4 0 1 1 6 0zM9 9.4l10.5-2.3", true),
    CHECK("M4.5 12.8l4.8 4.7 10.2-11", true),
    GEAR("M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0 2 2 0 1 0-4 0M7 17a2 2 0 1 0 4 0 2 2 0 1 0-4 0", true),
}

@Composable
fun Symbol(icon: Icon, size: Dp = 22.dp, color: Color = C.text, modifier: Modifier = Modifier) {
    val path = remember(icon) { PathParser().parsePathString(icon.path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (icon.stroke) drawPath(path, color, style = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)) else drawPath(path, color)
        }
    }
}
