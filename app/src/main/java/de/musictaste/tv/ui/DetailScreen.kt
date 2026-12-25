package de.musictaste.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.musictaste.tv.data.Item
import de.musictaste.tv.data.Taste
import de.musictaste.tv.data.Track
import de.musictaste.tv.logic.Rating
import de.musictaste.tv.web.AppleError

fun clock(ms: Long): String = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

/** Album oder Playlist: links Cover und Wertung, rechts die Songs */
@Composable
fun DetailScreen(state: AppState, item: Item) {
    val taste by state.store.taste.collectAsState()
    var tracks by remember { mutableStateOf<List<Track>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // Von links kommend beginnt die Liste beim ersten Song, danach dort, wo du zuletzt warst.
    val entry = LocalEntry.current
    var row by remember { mutableIntStateOf(entry.focus.removePrefix("track:").toIntOrNull() ?: 0) }
    val doors = remember { HashMap<Int, FocusRequester>().apply { put(row, FocusRequester()) } }
    LaunchedEffect(attempt) {
        error = null
        try { tracks = state.tracks(item) } catch (e: AppleError) { error = e.message }
    }
    val color = (coverColor(item.color.ifEmpty { tracks?.firstOrNull()?.color.orEmpty() }) ?: Color(0xFF3A3450)).deep(.22f)
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(color, lerp(color, C.bg, .82f)))))

    Row(Modifier.fillMaxSize().padding(start = EDGE)) {
        Column(Modifier.width(300.dp).fillMaxHeight().padding(vertical = 30.dp), verticalArrangement = Arrangement.Center) {
            Cover(item.art, 208.dp, 12.dp)
            ChromeTitle(item.title, 30.dp, 300.dp, Modifier.padding(top = 12.dp), lines = 2)
            val count = tracks?.size ?: item.count
            T(
                listOfNotNull(item.subtitle.ifEmpty { null }, item.year.ifEmpty { null }, if (count > 0) "$count Songs" else null).joinToString(" · "),
                15.sp, C.sub, FontWeight.SemiBold, Modifier.padding(top = 2.dp),
            )
            Score(taste, item, tracks)
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton("Abspielen", "play", { state.apple.play(item); state.openPlayer() }, icon = Icon.PLAY)
                RoundButton(Icon.SHUFFLE, "Zufällig abspielen", "shuffle", { state.apple.play(item, shuffle = true); state.openPlayer() }, active = true)
                if (item.isAlbum) RoundButton(Icon.STAR, "Album bewerten", "rate", { state.rate(RateTarget.Album(item.albumKey, item.title, item.subtitle, item.art)) }, active = true)
            }
        }
        val list = tracks
        when {
            list == null || list.isEmpty() -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                T(error ?: if (list == null) "Lädt …" else "Hier sind keine Songs.", 17.sp, C.sub, lines = 2)
                if (error != null) PillButton("Nochmal versuchen", "retry", { attempt++ }, Modifier.padding(top = 16.dp))
            }
            else -> PinnedScroll(200.dp) {
                LazyColumn(Modifier.fillMaxSize().enterAt { doors.getValue(row) }, state = LocalEntry.current.list("tracks"), contentPadding = PaddingValues(start = 26.dp, end = EDGE, top = 34.dp, bottom = 34.dp)) {
                    itemsIndexed(list, key = { i, it -> "$i${it.id}" }) { i, track ->
                        SongRow(state, taste, track, if (item.isAlbum && track.number > 0) track.number else i + 1, "track:$i", showArtist = !item.isAlbum || track.artist != item.subtitle, requester = doors.getOrPut(i) { FocusRequester() }, onFocus = { row = i }) {
                            state.apple.play(item, index = track.index)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Score(taste: Taste, item: Item, tracks: List<Track>?) {
    val total = remember(taste, tracks) { tracks.orEmpty().distinctBy { it.key }.sumOf { taste.song(it.key).plays } }
    if (!item.isAlbum) { if (total > 0) T(plays(total), 14.sp, C.sub, modifier = Modifier.padding(top = 8.dp)); return }
    val score = remember(taste, item) { taste.album(item.albumKey) }
    Row(Modifier.padding(top = 10.dp).height(46.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Sticker(score.value, 44.dp)
        Column {
            T(
                when { score.manual -> "Von dir gesetzt"; score.ratedSongs == 0 -> "Noch nicht bewertet"; score.ratedSongs == 1 -> "Schnitt aus 1 Song"; else -> "Schnitt aus ${score.ratedSongs} Songs" },
                15.sp, C.text, FontWeight.SemiBold,
            )
            if (total > 0) T(plays(total), 13.sp, C.sub)
        }
    }
}

/** Eine Songzeile. OK spielt ab, OK gedrückt halten bewertet. */
@Composable
fun SongRow(
    state: AppState, taste: Taste, track: Track, number: Int?, focusKey: String,
    showCover: Boolean = false, showArtist: Boolean = true, requester: FocusRequester = remember { FocusRequester() }, onFocus: () -> Unit = {}, onPlay: () -> Unit,
) {
    val info = taste.song(track.key)
    val now by state.apple.now.collectAsState()
    val current = now?.key == track.key
    val color = Rating.color(info.rating).text
    Press(
        focusKey, { if (track.playable) onPlay() else state.apple.say("Diesen Song gibt es bei Apple gerade nicht.") }, Modifier.fillMaxWidth(),
        onLong = { state.rate(track) }, onFocus = { state.glow = track.color; onFocus() }, requester = requester, radius = 13.dp, lift = 1.02f, label = "${track.title}, ${track.artist}",
    ) { focused ->
        Row(
            Modifier.fillMaxWidth().height(56.dp).background(if (focused) Color(0x33FFFFFF) else Color.Transparent, RoundedCornerShape(13.dp)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCover) Cover(track.art, 42.dp, 7.dp)
            else Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                if (current) Symbol(Icon.NOTE, 17.dp, C.accent) else T("${number ?: ""}", 15.sp, C.dim, align = TextAlign.Center)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                T(track.title, 17.sp, if (track.playable) color else C.dim, FontWeight.SemiBold)
                if (showArtist && track.artist.isNotEmpty()) T(track.artist, 13.sp, C.sub)
            }
            info.tags.take(if (showArtist) 1 else 2).forEach { TagChip(it); Spacer(Modifier.width(8.dp)) }
            if (info.plays > 0) T("${info.plays}×", 14.sp, C.sub, FontWeight.SemiBold, Modifier.padding(horizontal = 6.dp))
            Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { if (info.rating != null || focused) Sticker(info.rating?.toDouble(), 30.dp) }
            T(clock(track.durationMs), 14.sp, C.dim, align = TextAlign.End, modifier = Modifier.width(44.dp))
        }
    }
}
