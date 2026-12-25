package de.musictaste.tv.ui

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay

val LocalEntry = compositionLocalOf<Entry> { error("Entry fehlt") }

/**
 * Alles, was man mit dem Steuerkreuz erreichen kann.
 *
 * Unter dem Fokus wird es größer und bekommt den Chromrahmen aus MusicTaste. So siehst du vom Sofa aus sofort, wo du bist.
 *
 * @param focusKey Name für das Fokus-Gedächtnis, je Bildschirm eindeutig
 * @param onLong OK gedrückt halten
 */
@Composable
fun Press(
    focusKey: String, onClick: () -> Unit, modifier: Modifier = Modifier, onLong: (() -> Unit)? = null, onFocus: () -> Unit = {},
    radius: Dp = 14.dp, lift: Float = 1.06f, ring: Boolean = true, label: String? = null, align: Alignment = Alignment.TopStart,
    requester: FocusRequester = remember { FocusRequester() },
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val entry = LocalEntry.current
    var focused by remember { mutableStateOf(false) }
    var down by remember { mutableStateOf(false) }
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLong)
    val scale by animateFloatAsState(if (focused) (if (down) (1 + lift) / 2 else lift) else 1f, tween(150), label = "Fokus")

    LaunchedEffect(entry, entry.refocus) { if (entry.focus == focusKey && !focused) runCatching { requester.requestFocus() } }

    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (ring && focused) Modifier.chromeRing(radius) else Modifier)
            .focusRequester(requester)
            .onFocusChanged { if (it.isFocused != focused) { focused = it.isFocused; down = false; if (focused) { entry.focus = focusKey; onFocus() } } }
            .onKeyEvent { e ->
                val key = e.nativeKeyEvent
                if (key.keyCode != KeyEvent.KEYCODE_DPAD_CENTER && key.keyCode != KeyEvent.KEYCODE_ENTER && key.keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) return@onKeyEvent false
                if (key.action == KeyEvent.ACTION_DOWN) {
                    if (key.repeatCount == 0) down = true
                    else if (down && long != null) { down = false; long?.invoke() }
                } else if (down) { down = false; click() }
                true
            }
            .focusable()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { long?.invoke() }, onTap = { click() }) }
            .semantics { role = Role.Button; if (label != null) contentDescription = label; onClick { click(); true } },
        contentAlignment = align,
    ) { content(focused) }
}

// ---------- Metall ----------

/** Der Chromverlauf aus MusicTaste: dunkel → fast weiß → dunkel → hell → dunkel, wie eine gebogene Metallkante */
val chromeStops = arrayOf(0f to Color(0xFF8A8A8A), .24f to Color(0xFFFAF9F9), .52f to Color(0xFF666666), .76f to Color(0xFFD6D6D6), 1f to Color(0xFF4E4E4E))

/** Metallrahmen um ein Element. Alle paar Sekunden läuft ein Lichtstreifen darüber. */
fun Modifier.chromeRing(radius: Dp, width: Dp = 3.dp, gap: Dp = 2.dp, always: Boolean = false): Modifier = composed {
    // Zwischen zwei Glanzläufen steht die Animation still und kostet nichts.
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (always) delay(1500)
        while (true) {
            sweep.snapTo(0f)
            sweep.animateTo(1f, tween(1100, easing = LinearEasing))
            delay(7000)
        }
    }
    drawWithContent { drawContent(); drawRing(radius.toPx(), width.toPx(), gap.toPx(), sweep.value) }
}

private fun ContentDrawScope.drawRing(radius: Float, width: Float, gap: Float, sweep: Float) {
    fun box(out: Float) = Path().apply {
        addRoundRect(RoundRect(-out, -out, size.width + out, size.height + out, CornerRadius(minOf(radius, size.height / 2) + out)))
    }
    val outer = box(gap + width)
    val frame = Path().apply { op(outer, box(gap), PathOperation.Difference) }
    // schmale dunkle Fuge zwischen Bild und Metall, damit sich der Rahmen auch auf hellen Covern abhebt
    drawPath(Path().apply { op(box(gap), box(0f), PathOperation.Difference) }, Color.Black, alpha = .55f)
    drawPath(frame, Brush.linearGradient(*chromeStops, start = Offset(0f, 0f), end = Offset(size.width * .12f, size.height)))
    if (sweep <= 0f || sweep >= 1f) return
    clipPath(frame) {
        val band = maxOf(size.width * .35f, 60f)
        val x = -band * 2 + (size.width + band * 4) * sweep
        rotate(15f, Offset(x, size.height / 2)) {
            drawRect(
                Brush.horizontalGradient(0f to Color.Transparent, .5f to Color.White, 1f to Color.Transparent, startX = x - band / 2, endX = x + band / 2),
                Offset(x - band / 2, -size.height), Size(band, size.height * 3),
            )
        }
    }
}

// ---------- Scrollen ----------

/** Eine Gruppe, die man immer an der gewählten Stelle betritt: Von unten kommend landest du auf dem offenen Reiter, nicht auf dem nächstbesten. */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.enterAt(selected: () -> FocusRequester): Modifier = focusProperties { enter = { selected() } }.focusGroup()

/** Hält das fokussierte Element immer an derselben Stelle, statt es nur knapp ins Bild zu schieben (wie bei tvOS). null = gar nicht scrollen */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PinnedScroll(at: Dp?, content: @Composable () -> Unit) {
    val px = with(LocalDensity.current) { at?.toPx() }
    val spec = remember(px) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = if (px == null) 0f else offset - px
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}
