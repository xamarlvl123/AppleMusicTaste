package de.musictaste.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.musictaste.tv.data.Item
import de.musictaste.tv.data.Taste
import java.util.Calendar

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..10 -> "Guten Morgen"
    in 11..16 -> "Guten Tag"
    in 17..22 -> "Guten Abend"
    else -> "Gute Nacht"
}

@Composable
fun HomeScreen(state: AppState) {
    val taste by state.store.taste.collectAsState()
    val entry = LocalEntry.current
    val hello = remember { greeting() }
    LaunchedEffect(Unit) { state.recent.refreshIfOld(); state.added.refreshIfOld() }
    val list = entry.list("home")
    // Nach unten rutscht immer eine ganze Reihe samt Überschrift nach oben. Bei der ersten Reihe bleibt die Begrüßung stehen.
    var row by remember { mutableIntStateOf(-1) }
    LaunchedEffect(row) { if (row >= 0) list.animateScrollToItem(if (row == 1) 0 else row) }
    val shelf: @Composable (Int, String, String, Feed<Item>) -> Unit = { i, title, name, feed ->
        Box(Modifier.onFocusChanged { if (it.hasFocus) row = i }) { Shelf(state, taste, title, name, feed, big = i == 1) }
    }
    PinnedScroll(null) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 230.dp)) {
            item("hello") { ChromeTitle(hello, 40.dp, 700.dp, Modifier.padding(start = EDGE, bottom = 2.dp)) }
            item("recent") { shelf(1, "Zuletzt gehört", "recent", state.recent) }
            item("playlists") { shelf(2, "Meine Playlists", "playlists", state.playlists) }
            item("albums") { shelf(3, "Meine Alben", "albums", state.albums) }
            item("added") { shelf(4, "Zuletzt hinzugefügt", "added", state.added) }
        }
    }
}

/** Eine Reihe zum seitlichen Durchblättern */
@Composable
private fun Shelf(state: AppState, taste: Taste, title: String, name: String, feed: Feed<Item>, big: Boolean) {
    if (feed.loaded && feed.items.isEmpty()) return
    val list = LocalEntry.current.list(name)
    val height = if (big) 262.dp else 206.dp
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        T(title, 20.sp, C.text, FontWeight.SemiBold, Modifier.padding(start = EDGE))
        val error = feed.error
        if (feed.items.isEmpty()) {
            Box(Modifier.height(height).padding(start = EDGE), contentAlignment = Alignment.CenterStart) {
                if (error != null) PillButton("$error  Nochmal versuchen", "retry:$name", { feed.refresh() }) else T("Lädt …", 16.sp, C.dim)
            }
            return
        }
        PinnedScroll(EDGE) {
            LazyRow(
                Modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = EDGE, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(if (big) 24.dp else 22.dp),
            ) {
                // Der Platz ist der Schlüssel, nicht das Album: Kommt vorne etwas dazu, bleibt der Fokus stehen.
                itemsIndexed(feed.items, key = { i, _ -> i }) { i, item ->
                    if (i >= feed.items.size - 12) LaunchedEffect(feed.items.size) { feed.more() }
                    if (big) BigCard(state, taste, item, "$name:$i") else ItemCard(state, taste, item, "$name:$i", 140.dp)
                }
            }
        }
    }
}

/** Große Karte: Cover mit eingefärbtem Textfeld darunter, wie „Top-Auswahl“ bei Apple */
@Composable
private fun BigCard(state: AppState, taste: Taste, item: Item, focusKey: String) {
    val tint = (coverColor(item.color) ?: Color(0xFF3A3450)).deep()
    Press(focusKey, { state.open(item) }, onLong = { state.apple.play(item) }, onFocus = { state.glow = item.color }, radius = 16.dp, label = item.title) {
        Column(Modifier.width(176.dp).clip(RoundedCornerShape(16.dp)).background(Brush.verticalGradient(listOf(tint, lerp(tint, Color.Black, .35f))))) {
            Cover(item.art, 176.dp, 0.dp)
            Column(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 12.dp), verticalArrangement = Arrangement.Center) {
                T(item.title, 15.sp, C.text, FontWeight.SemiBold)
                T(item.subtitle.ifEmpty { "Playlist" }, 13.sp, C.sub)
            }
        }
        AlbumSticker(taste, item, Modifier.align(Alignment.TopEnd))
    }
}

/** Cover mit Titel darunter */
@Composable
fun ItemCard(state: AppState, taste: Taste, item: Item, focusKey: String, size: Dp) {
    Column(Modifier.width(size)) {
        Press(focusKey, { state.open(item) }, onLong = { state.apple.play(item) }, onFocus = { state.glow = item.color }, label = item.title) {
            Cover(item.art, size, 14.dp)
            AlbumSticker(taste, item, Modifier.align(Alignment.TopEnd))
        }
        T(item.title, 14.sp, C.text, FontWeight.SemiBold, Modifier.padding(top = 10.dp))
        if (item.subtitle.isNotEmpty()) T(item.subtitle, 13.sp, C.sub)
    }
}

@Composable
private fun AlbumSticker(taste: Taste, item: Item, modifier: Modifier) {
    if (!item.isAlbum) return
    val score = remember(taste, item) { taste.album(item.albumKey) }
    if (score.value != null) Box(modifier.padding(7.dp)) { Sticker(score.value, 32.dp) }
}
