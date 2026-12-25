package de.musictaste.tv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.musictaste.tv.web.Connection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Bilder werden auf Fernsehern am Rand oft etwas abgeschnitten, deshalb überall dieser Abstand. */
val EDGE = 48.dp
private const val PLAYER_TAB = "tab:PLAYER"

@Composable
fun Root(state: AppState) {
    val connection by state.apple.connection.collectAsState()
    Box(Modifier.fillMaxSize().background(C.bg)) {
        if (connection != Connection.READY) {
            CompositionLocalProvider(LocalEntry provides remember(connection) { Entry(Screen.Root, "main") }) { Welcome(state, connection) }
        } else {
            val entry = state.top
            key(entry) {
                CompositionLocalProvider(LocalEntry provides entry) {
                    when (val screen = entry.screen) {
                        Screen.Root -> RootTabs(state)
                        is Screen.Detail -> DetailScreen(state, screen.item)
                        Screen.Player -> PlayerScreen(state)
                        Screen.Import -> ImportScreen(state)
                    }
                }
            }
        }
        Toast(state)
        state.rating?.let { RatingOverlay(state, it) }
    }
}

@Composable
private fun RootTabs(state: AppState) {
    GlowBackdrop(state.glow)
    Column(Modifier.fillMaxSize()) {
        TabBar(state)
        Box(Modifier.fillMaxSize()) {
            when (state.tab) {
                Tab.HOME -> HomeScreen(state)
                Tab.LIBRARY -> LibraryScreen(state)
                Tab.SETTINGS -> SettingsScreen(state)
            }
        }
    }
}

/** Die schwebende Leiste oben, wie bei Apple TV. Reiter wechseln schon beim Darüberfahren. */
@Composable
private fun TabBar(state: AppState) {
    val now by state.apple.now.collectAsState()
    val entry = LocalEntry.current
    val doors = remember { Tab.entries.associateWith { FocusRequester() } }
    val playerDoor = remember { FocusRequester() }
    Box(Modifier.fillMaxWidth().height(70.dp).padding(top = 14.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.chromeRing(100.dp, width = 1.5.dp, gap = 0.dp, always = true).background(Color(0xCC1B1730), CircleShape).padding(5.dp).enterAt { if (entry.focus == PLAYER_TAB) playerDoor else doors.getValue(state.tab) },
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            TabPill(state, Tab.HOME, doors.getValue(Tab.HOME))
            TabPill(state, Tab.LIBRARY, doors.getValue(Tab.LIBRARY))
            now?.let { song ->
                Press(PLAYER_TAB, { state.openPlayer() }, requester = playerDoor, radius = 100.dp, lift = 1.08f, ring = false, label = "Läuft gerade: ${song.title}") { focused ->
                    Row(
                        Modifier.height(38.dp).background(if (focused) Color.White else Color.Transparent, CircleShape).padding(start = 5.dp, end = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(song.art, 28.dp, 14.dp)
                        T("Läuft gerade", 16.sp, if (focused) Color.Black else C.text, FontWeight.SemiBold)
                    }
                }
            }
            TabPill(state, Tab.SETTINGS, doors.getValue(Tab.SETTINGS))
        }
    }
}

@Composable
private fun TabPill(state: AppState, tab: Tab, door: FocusRequester) {
    val selected = state.tab == tab
    Press("tab:$tab", { state.tab = tab }, radius = 100.dp, lift = 1.08f, ring = false, label = tab.label, onFocus = { state.tab = tab }, requester = door) { focused ->
        Box(
            Modifier.height(38.dp).background(if (focused) Color.White else if (selected) Color(0x38FFFFFF) else Color.Transparent, CircleShape).padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) { T(tab.label, 16.sp, if (focused) Color.Black else C.text, FontWeight.SemiBold) }
    }
}

/** Kurze Meldung unten, zum Beispiel wenn Apple einen Song nicht abspielt */
@Composable
private fun Toast(state: AppState) {
    var text by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { state.apple.messages.collectLatest { text = it; visible = true; delay(5000); visible = false } }
    Box(Modifier.fillMaxSize().padding(bottom = 26.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible, enter = fadeIn() + slideInVertically { it }, exit = fadeOut()) {
            T(
                text, 16.sp, C.text, FontWeight.SemiBold, lines = 2,
                modifier = Modifier.widthIn(max = 640.dp).background(Color(0xF22A2440), RoundedCornerShape(22.dp)).padding(horizontal = 22.dp, vertical = 12.dp),
            )
        }
    }
}

/** Vor der Anmeldung, beim Laden und wenn Apple nicht erreichbar ist */
@Composable
private fun Welcome(state: AppState, connection: Connection) {
    GlowBackdrop("")
    Column(Modifier.fillMaxSize().padding(EDGE), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        ChromeTitle("MusicTaste TV", 62.dp, 860.dp)
        val text = when (connection) {
            Connection.SIGNED_OUT -> "Melde dich einmal bei Apple Music an. Das passiert auf Apples eigener Seite, die App sieht dein Passwort nicht."
            Connection.FAILED -> "Apple Music lässt sich gerade nicht öffnen. Prüfe das WLAN und versuche es noch einmal."
            else -> "Apple Music wird geöffnet …"
        }
        T(text, 18.sp, C.sub, lines = 3, align = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 26.sp, modifier = Modifier.padding(top = 10.dp).widthIn(max = 560.dp))
        if (connection == Connection.LOADING) return@Column
        Row(Modifier.padding(top = 30.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            if (connection == Connection.SIGNED_OUT) PillButton("Bei Apple anmelden", "main", { state.apple.signIn() }, height = 50.dp)
            else PillButton("Neu laden", "main", { state.apple.reload() }, height = 50.dp)
            PillButton("Webplayer zeigen", "site", { state.apple.showSite(true) }, height = 50.dp)
        }
    }
}
