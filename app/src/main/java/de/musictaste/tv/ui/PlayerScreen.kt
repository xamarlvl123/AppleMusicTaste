package de.musictaste.tv.ui

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.musictaste.tv.data.LyricLine
import de.musictaste.tv.data.Neighbor
import de.musictaste.tv.data.NowPlaying
import de.musictaste.tv.data.Playback
import de.musictaste.tv.logic.Rating
import de.musictaste.tv.web.AppleError
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun PlayerScreen(state: AppState) {
    val now by state.apple.now.collectAsState()
    val playback by state.apple.playback.collectAsState()
    val taste by state.store.taste.collectAsState()
    val song = now
    CoverBackdrop(song?.art.orEmpty(), if (state.lyrics) .5f else .42f)
    if (song == null) {
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            T(if (playback.loading) "Lädt …" else "Gleich geht’s los …", 20.sp, C.sub)
            Box(Modifier.size(1.dp)) { Press("toggle", {}, ring = false) {} }
        }
        return
    }
    val info = taste.song(song.key)
    val titleColor = Rating.color(info.rating).text

    if (state.lyrics) Row(Modifier.fillMaxSize().padding(start = EDGE)) {
        Column(Modifier.width(330.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Cover(song.art, 236.dp, 14.dp, Modifier.chromeRing(14.dp, 2.dp, 0.dp, always = true))
            T(song.title, 22.sp, titleColor, FontWeight.ExtraBold, Modifier.padding(top = 16.dp), lines = 2, lineHeight = 27.sp)
            T(song.artist, 17.sp, C.sub, FontWeight.SemiBold, Modifier.padding(top = 2.dp))
            SongFacts(info, Modifier.padding(top = 8.dp), maxTags = 1)
            Progress(state, playback, Modifier.padding(top = 10.dp))
            Controls(state, song, playback, Modifier.padding(top = 8.dp), compact = true)
        }
        Lyrics(state, song, playback, Modifier.weight(1f))
    } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        Covers(song)
        T(song.title, 25.sp, titleColor, FontWeight.ExtraBold, Modifier.padding(top = 14.dp).width(620.dp), align = TextAlign.Center)
        T(listOf(song.artist, song.album).filter { it.isNotEmpty() }.joinToString(" · "), 16.sp, C.sub, FontWeight.SemiBold, Modifier.padding(top = 2.dp).width(620.dp), align = TextAlign.Center)
        SongFacts(info, Modifier.padding(top = 6.dp))
        Progress(state, playback, Modifier.width(620.dp).padding(top = 6.dp))
        Controls(state, song, playback, Modifier.padding(top = 6.dp))
    }
    if (playback.preview) T("Nur Hörprobe: Apple gibt gerade nicht den ganzen Song frei.", 14.sp, C.yellow, FontWeight.SemiBold, Modifier.padding(start = EDGE, top = 12.dp))
}

/** Aktuelles Cover groß, Nachbarn aus der Warteschlange links und rechts angeschnitten */
@Composable
private fun Covers(song: NowPlaying) {
    AnimatedContent(
        song, Modifier.fillMaxWidth().height(276.dp), contentKey = { it.id + it.title }, label = "Cover",
        transitionSpec = { (fadeIn(tween(350)) + scaleIn(tween(350), .94f)) togetherWith fadeOut(tween(250)) },
    ) { s ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            s.prev?.let { Side(it, (-330).dp) }
            s.next?.let { Side(it, 330.dp) }
            Cover(s.art, 268.dp, 16.dp, Modifier.chromeRing(16.dp, 2.dp, 0.dp, always = true))
        }
    }
}

@Composable
private fun Side(n: Neighbor, x: Dp) = Column(Modifier.offset(x = x).alpha(.55f), horizontalAlignment = Alignment.CenterHorizontally) {
    Cover(n.art, 196.dp, 14.dp)
    T(n.title, 13.sp, C.text, FontWeight.SemiBold, Modifier.width(196.dp).padding(top = 6.dp), align = TextAlign.Center)
}

@Composable
private fun Controls(state: AppState, song: NowPlaying, playback: Playback, modifier: Modifier, compact: Boolean = false) {
    val apple = state.apple
    val s = if (compact) 38.dp else 46.dp
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icon.SHUFFLE, "Zufall " + if (playback.shuffle) "an" else "aus", "shuffle", { apple.shuffle() }, s, playback.shuffle)
        RoundButton(Icon.PREV, "Zurück", "prev", { apple.prev() }, s)
        RoundButton(if (playback.playing || playback.loading) Icon.PAUSE else Icon.PLAY, if (playback.playing) "Pause" else "Abspielen", "toggle", { apple.toggle() }, if (compact) 46.dp else 58.dp)
        RoundButton(Icon.NEXT, "Weiter", "next", { apple.next() }, s)
        RoundButton(Icon.REPEAT, listOf("Wiederholen aus", "Song wiederholen", "Alle wiederholen")[playback.repeat.coerceIn(0, 2)], "repeat", { apple.repeat() }, s, playback.repeat > 0, if (playback.repeat == 1) "1" else null)
        RoundButton(Icon.LYRICS, "Songtext", "lyrics", { state.toggleLyrics() }, s, state.lyrics)
        RoundButton(Icon.STAR, "Bewerten", "rate", { state.rate(song) }, s)
    }
}

/** Fortschritt. Im Fokus spulen links und rechts um 10 Sekunden, gedrückt halten spult weiter. */
@Composable
private fun Progress(state: AppState, playback: Playback, modifier: Modifier) {
    var clockNow by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(playback) { clockNow = SystemClock.elapsedRealtime(); while (isActive && playback.playing) { delay(250); clockNow = SystemClock.elapsedRealtime() } }
    val position = playback.positionAt(clockNow)
    val fraction = if (playback.durationMs > 0) (position.toFloat() / playback.durationMs).coerceIn(0f, 1f) else 0f
    var focused by remember { mutableStateOf(false) }
    val height by animateFloatAsState(if (focused) 12f else 6f, label = "Leiste")
    // Beim Gedrückthalten nur anzeigen und erst danach spulen: sonst müsste Apple zehnmal je Sekunde neu laden.
    var target by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(target) { if (target >= 0) { delay(350); state.apple.seek(target); target = -1 } }
    val shown = if (target >= 0 && playback.durationMs > 0) target.toFloat() / playback.durationMs else fraction
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(22.dp)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    val key = e.nativeKeyEvent
                    val step = when (key.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -10_000L; KeyEvent.KEYCODE_DPAD_RIGHT -> 10_000L; else -> return@onKeyEvent false }
                    if (key.action == KeyEvent.ACTION_DOWN) target = ((if (target >= 0) target else position) + step).coerceIn(0, maxOf(0, playback.durationMs - 1000))
                    true
                }
                .focusable().semantics { contentDescription = "Fortschritt" },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(height.dp).then(if (focused) Modifier.chromeRing(100.dp, 2.dp, 1.dp) else Modifier).background(Color(0x40FFFFFF), CircleShape)) {
                Box(Modifier.fillMaxWidth(shown.coerceIn(0f, 1f)).fillMaxHeight().background(Brush.verticalGradient(listOf(Color.White, Color(0xFFB9BCC4), Color.White)), CircleShape))
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            val at = if (target >= 0) target else position
            T(clock(at), 13.sp, C.sub)
            T("-" + clock(maxOf(0, playback.durationMs - at)), 13.sp, C.sub)
        }
    }
}

@Composable
private fun Lyrics(state: AppState, song: NowPlaying, playback: Playback, modifier: Modifier) {
    var lines by remember(song.id) { mutableStateOf<List<LyricLine>?>(null) }
    var message by remember(song.id) { mutableStateOf("Songtext lädt …") }
    LaunchedEffect(song.id) {
        try {
            lines = state.apple.lyrics(song.catalogId)
            message = "Für diesen Song hat Apple keinen Text."
        } catch (_: AppleError) { message = "Der Songtext ließ sich nicht laden." }
    }
    val text = lines
    if (text.isNullOrEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T(message, 20.sp, C.sub, FontWeight.SemiBold) }
        return
    }
    val synced = text.any { it.startMs >= 0 }
    var active by remember(text) { mutableIntStateOf(-1) }
    val list = rememberLazyListState()
    LaunchedEffect(text, playback) {
        while (isActive) {
            // eine Spur früher, damit die Zeile schon hell ist, wenn gesungen wird
            val at = playback.positionAt(SystemClock.elapsedRealtime()) + 250
            active = if (synced) text.indexOfLast { it.startMs in 0..at } else -1
            if (!playback.playing) break
            delay(120)
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val half = maxHeight / 2 - 60.dp
        LaunchedEffect(active) { if (active >= 0) list.animateScrollToItem(active) }
        LazyColumn(
            Modifier.fillMaxSize().padding(start = 44.dp, end = EDGE), state = list, userScrollEnabled = false,
            contentPadding = PaddingValues(top = half, bottom = maxHeight / 2), verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            itemsIndexed(text) { i, line ->
                val on = i == active || !synced
                val color by animateColorAsState(if (on) Color.White else Color.White.copy(alpha = if (i < active) .28f else .42f), tween(300), label = "Zeile")
                val scale by animateFloatAsState(if (i == active) 1f else .94f, tween(300), label = "Zeile")
                T(
                    line.text, 29.sp, color, FontWeight.ExtraBold, lines = 4, lineHeight = 36.sp,
                    modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f) },
                )
            }
        }
    }
}
