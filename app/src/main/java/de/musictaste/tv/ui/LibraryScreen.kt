package de.musictaste.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.musictaste.tv.data.Item
import de.musictaste.tv.data.Taste

enum class Part(val label: String) { ADDED("Zuletzt hinzugefügt"), PLAYLISTS("Playlists"), ALBUMS("Alben"), SONGS("Songs") }

@Composable
fun LibraryScreen(state: AppState) {
    val taste by state.store.taste.collectAsState()
    val part = state.part
    val doors = remember { Part.entries.associateWith { FocusRequester() } }
    LaunchedEffect(part) { when (part) { Part.ADDED -> state.added.first(); Part.PLAYLISTS -> state.playlists.first(); Part.ALBUMS -> state.albums.first(); Part.SONGS -> state.songs.first() } }
    Row(Modifier.fillMaxSize().padding(start = EDGE)) {
        Column(Modifier.width(212.dp).padding(top = 4.dp).enterAt { doors.getValue(state.part) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ChromeTitle("Mediathek", 27.dp, 212.dp, Modifier.padding(bottom = 6.dp))
            Part.entries.forEach { p ->
                val selected = part == p
                Press("part:$p", { state.part = p }, Modifier.fillMaxWidth(), radius = 14.dp, lift = 1.04f, label = p.label, onFocus = { state.part = p }, requester = doors.getValue(p)) { focused ->
                    Row(
                        Modifier.fillMaxWidth().height(46.dp)
                            .background(if (focused) Color.White else if (selected) C.glass else Color.Transparent, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { T(p.label, 17.sp, if (focused) Color.Black else if (selected) C.text else C.sub, FontWeight.SemiBold) }
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            when (part) {
                Part.ADDED -> Grid(state, taste, "added", state.added)
                Part.PLAYLISTS -> Grid(state, taste, "playlists", state.playlists)
                Part.ALBUMS -> Grid(state, taste, "albums", state.albums)
                Part.SONGS -> Songs(state, taste)
            }
        }
    }
}

@Composable
private fun <T> Waiting(feed: Feed<T>, empty: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val error = feed.error
        when {
            error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T(error, 17.sp, C.sub, lines = 2, modifier = Modifier.padding(bottom = 16.dp))
                PillButton("Nochmal versuchen", "retry", { feed.refresh() })
            }
            feed.loaded -> T(empty, 17.sp, C.sub, lines = 2)
            else -> T("Lädt …", 17.sp, C.dim)
        }
    }
}

@Composable
private fun Grid(state: AppState, taste: Taste, name: String, feed: Feed<Item>) {
    if (feed.items.isEmpty()) return Waiting(feed, "Hier ist noch nichts. Füge in Apple Music etwas zu deiner Mediathek hinzu.")
    PinnedScroll(118.dp) {
        LazyVerticalGrid(
            GridCells.Fixed(4), Modifier.fillMaxSize(), state = LocalEntry.current.grid("lib:$name"),
            contentPadding = PaddingValues(start = 30.dp, end = EDGE, top = 12.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            itemsIndexed(feed.items, key = { i, it -> "$i${it.id}" }) { i, item ->
                if (i >= feed.items.size - 16) LaunchedEffect(feed.items.size) { feed.more() }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { ItemCard(state, taste, item, "lib:$name:$i", 136.dp) }
            }
        }
    }
}

@Composable
private fun Songs(state: AppState, taste: Taste) {
    val feed = state.songs
    if (feed.items.isEmpty()) return Waiting(feed, "Du hast noch keine Songs in deiner Mediathek.")
    PinnedScroll(180.dp) {
        LazyColumn(Modifier.fillMaxSize(), state = LocalEntry.current.list("songs"), contentPadding = PaddingValues(start = 24.dp, end = EDGE, top = 10.dp, bottom = 40.dp)) {
            itemsIndexed(feed.items, key = { i, it -> "$i${it.id}" }) { i, track ->
                if (i >= feed.items.size - 20) LaunchedEffect(feed.items.size) { feed.more() }
                SongRow(state, taste, track, null, "song:$i", showCover = true) {
                    // Ein Fenster um den Song als Warteschlange: Tausende Songs auf einmal wären Apple zu viel.
                    val from = maxOf(0, i - 20)
                    val window = feed.items.subList(from, minOf(feed.items.size, i + 180)).filter { it.playable }
                    state.apple.playSongs(window.map { it.id }, window.indexOf(track).coerceAtLeast(0))
                }
            }
        }
    }
}
