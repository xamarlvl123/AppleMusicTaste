package de.musictaste.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.musictaste.tv.BuildConfig
import de.musictaste.tv.data.ImportServer
import de.musictaste.tv.data.MusicTasteImport
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale

@Composable
fun SettingsScreen(state: AppState) {
    var sure by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize().padding(horizontal = EDGE), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            ChromeTitle("Einstellungen", 32.dp, 440.dp, Modifier.padding(bottom = 4.dp))
            Setting("MusicTaste übernehmen", "Wiedergaben, Tags und Bewertungen vom PC holen", "import") { state.open(Screen.Import, "main") }
            Setting("Webplayer öffnen", "Apples echte Seite, bedient mit dem Mauszeiger", "site") { state.apple.showSite(true) }
            Setting("Webplayer neu laden", "Hilft, wenn etwas hängt. Die Musik stoppt dabei.", "reload") { state.apple.reload() }
            Setting(if (sure) "Wirklich abmelden? Nochmal OK drücken" else "Von Apple Music abmelden", "Deine Bewertungen bleiben auf dem Fernseher", "out") {
                if (sure) { sure = false; state.apple.signOut() } else sure = true
            }
        }
        TechCheck(state)
    }
}

@Composable
private fun Setting(title: String, text: String, focusKey: String, onClick: () -> Unit) {
    Press(focusKey, onClick, Modifier.fillMaxWidth(), radius = 16.dp, lift = 1.03f, label = title) { focused ->
        Column(
            Modifier.fillMaxWidth().height(66.dp).background(if (focused) Color.White else C.glass, RoundedCornerShape(16.dp)).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            T(title, 17.sp, if (focused) Color.Black else C.text, FontWeight.SemiBold)
            T(text, 14.sp, if (focused) Color(0xB3000000) else C.sub)
        }
    }
}

/** Beantwortet auf einen Blick die wichtigste Frage: Laufen ganze Songs oder nur 30-Sekunden-Hörproben? */
@Composable
private fun TechCheck(state: AppState) {
    val playback by state.apple.playback.collectAsState()
    val taste by state.store.taste.collectAsState()
    var widevine by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { widevine = runCatching { state.apple.call("widevine").optBoolean("ok") }.getOrNull() }
    val longest = remember(playback) { state.app.tracker.longestMs }
    Column(Modifier.width(330.dp).background(C.panel, RoundedCornerShape(20.dp)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        T("Techniktest", 20.sp, C.text, FontWeight.ExtraBold)
        Check("Bei Apple angemeldet", true)
        Check("Kopierschutz (Widevine)", widevine)
        Check("Ganze Songs über 30 s", if (longest > 31_000) true else if (playback.preview) false else null, if (longest > 0) "am Stück ${clock(longest)}" else "spiele einen Song")
        T("${String.format(Locale.GERMAN, "%,d", taste.songs.values.count { it.rating != null })} Songs bewertet", 14.sp, C.sub)
        T("Version ${BuildConfig.VERSION_NAME} · Web-Technik ${state.apple.webViewVersion}", 13.sp, C.dim)
        T("Inoffizielle App, nicht von Apple. Webplayer-Technik gelernt von AMTV, © 2026 megarohas, MIT-Lizenz.", 12.sp, C.dim, lines = 3, lineHeight = 17.sp)
    }
}

@Composable
private fun Check(text: String, ok: Boolean?, note: String? = null) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        when (ok) {
            true -> Symbol(Icon.CHECK, 20.dp, C.green)
            false -> T("✕", 18.sp, C.red, FontWeight.ExtraBold, Modifier.width(20.dp))
            null -> T("–", 18.sp, C.dim, FontWeight.ExtraBold, Modifier.width(20.dp))
        }
        Column { T(text, 16.sp, C.text, FontWeight.SemiBold); if (note != null) T(note, 13.sp, C.sub) }
    }
}

@Composable
fun ImportScreen(state: AppState) {
    var status by remember { mutableStateOf("Warte auf deine Datei …") }
    val server = remember {
        ImportServer(File(state.app.cacheDir, "musictaste-import.sqlite"), onProgress = { status = "Empfange … $it %" }) { file ->
            status = "Lese deine Musik …"
            try {
                val data = MusicTasteImport.read(file)
                runBlocking { state.store.applyImport(data) }
                val n = { x: Int -> String.format(Locale.GERMAN, "%,d", x) }
                "Fertig! ${n(data.rated)} Bewertungen, ${n(data.plays)} Wiedergaben und ${n(data.tags.size)} Tags übernommen.".also { status = it }
            } catch (e: Exception) {
                status = "Das hat nicht geklappt. Ist das wirklich die Datei musictaste.sqlite?"
                throw IllegalArgumentException(status)
            }
        }
    }
    DisposableEffect(server) { server.start(); onDispose { server.stop() } }

    GlowBackdrop("")
    Column(Modifier.fillMaxSize().padding(horizontal = EDGE, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromeTitle("MusicTaste übernehmen", 36.dp, 860.dp)
        Step("1", "Schließe MusicTaste am PC. Der PC muss im selben WLAN sein wie der Fernseher.")
        Step("2", "Öffne am PC im Browser diese Adresse:")
        T(server.address ?: "Kein WLAN gefunden", 34.sp, C.text, FontWeight.ExtraBold, Modifier.padding(start = 44.dp))
        Step("3", "Wähle dort die Datei aus und gib diesen Code ein:")
        T(server.code, 42.sp, C.gold, FontWeight.Bold, Modifier.padding(start = 44.dp), family = Heros)
        T(status, 18.sp, C.text, FontWeight.SemiBold, lines = 2)
        PillButton("Fertig", "main", { state.back() })
        T("Hast du einen Song an beiden Geräten bewertet, gewinnt die neuere Zahl. Passwörter und Einstellungen aus MusicTaste werden nicht gelesen.", 14.sp, C.dim, lines = 2)
    }
}

@Composable
private fun Step(number: String, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
    Sticker(null, 30.dp, label = number)
    T(text, 18.sp, C.text)
}
