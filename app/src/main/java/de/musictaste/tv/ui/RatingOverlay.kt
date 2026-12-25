package de.musictaste.tv.ui

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Bewerten mit links und rechts. Stelle 0 heißt „keine Zahl“, danach kommen 1 bis 10. */
@Composable
fun RatingOverlay(state: AppState, target: RateTarget) {
    val taste = state.store.taste.collectAsState().value
    val isAlbum = target is RateTarget.Album
    val current: Int? = when (target) {
        is RateTarget.Song -> taste.song(target.key).rating
        is RateTarget.Album -> taste.album(target.key).let { if (it.manual) it.value?.toInt() else null }
    }
    // Unbewertete Songs starten in der Mitte: So sind es nie mehr als fünf Schritte.
    var choice by remember(target) { mutableIntStateOf(current ?: if (isAlbum) 0 else 6) }
    val requester = remember { FocusRequester() }
    var okDown by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(target) { requester.requestFocus() }

    Box(
        Modifier.fillMaxSize().background(Color(0xB3000000))
            .onPreviewKeyEvent { e ->
                val key = e.nativeKeyEvent
                val down = key.action == KeyEvent.ACTION_DOWN
                when (key.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (down) choice = maxOf(0, choice - 1)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) choice = minOf(10, choice + 1)
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                        // Nur ein neuer Druck zählt: Wer lange gedrückt hat, um hierher zu kommen, speichert nicht aus Versehen.
                        if (down && key.repeatCount == 0) okDown = true else if (!down && okDown) state.saveRating(choice.takeIf { it > 0 })
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> Unit
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusRequester(requester).focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(820.dp).chromeRing(28.dp, 2.5.dp, 0.dp, always = true).background(Color(0xF7161226), RoundedCornerShape(28.dp)).padding(horizontal = 34.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(target.art, 104.dp, 12.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    T(if (isAlbum) "Album bewerten" else "Song bewerten", 14.sp, C.accent, FontWeight.ExtraBold)
                    T(target.title, 25.sp, C.text, FontWeight.ExtraBold)
                    T(target.artist, 17.sp, C.sub, FontWeight.SemiBold)
                    val info = (target as? RateTarget.Song)?.let { taste.song(it.key) }
                    if (info != null && (info.plays > 0 || info.tags.isNotEmpty())) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (info.plays > 0) T(plays(info.plays), 14.sp, C.sub)
                        info.tags.take(3).forEach { TagChip(it) }
                    }
                }
            }
            Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(17.dp), verticalAlignment = Alignment.CenterVertically) {
                for (n in 0..10) {
                    val on = n == choice
                    val scale by animateFloatAsState(if (on) 1.32f else 1f, spring(.55f, 700f), label = "Zahl")
                    Box(
                        Modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (on) 1f else .62f; compositingStrategy = CompositingStrategy.ModulateAlpha }.then(if (on) Modifier.chromeRing(100.dp, 3.dp, 3.dp) else Modifier),
                    ) { Sticker(if (n == 0) null else n.toDouble(), 48.dp, label = if (n > 0) "$n" else if (isAlbum) "Ø" else "–") }
                }
            }
            val zero = if (isAlbum) "Schnitt der Songs verwenden" else "Bewertung entfernen"
            T("◀  ▶  wählen      OK  ${if (choice == 0) zero else "$choice speichern"}      Zurück  abbrechen", 15.sp, C.sub, FontWeight.SemiBold, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
