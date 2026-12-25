package de.musictaste.tv.data

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Winzige Webseite auf dem Fernseher, über die du deine MusicTaste-Datei vom PC schickst.
 *
 * Welches Problem löst das? Dateien auf einen Fire TV Stick zu bekommen ist mühsam. Eine Adresse im Browser öffnen
 * kann jeder PC. Die Seite läuft nur, solange der Bildschirm „MusicTaste übernehmen“ offen ist, nur im Heimnetz und nur
 * mit dem angezeigten Code. Die empfangene Datei wird nach dem Lesen gelöscht.
 */
class ImportServer(private val target: File, private val onProgress: (Int) -> Unit, private val onFile: (File) -> String) {
    private val socket = try { ServerSocket(8080) } catch (_: java.io.IOException) { ServerSocket(0) }
    val code: String = (1000 + SecureRandom().nextInt(9000)).toString()
    val address: String? = localAddress()?.let { "http://$it:${socket.localPort}" }
    @Volatile private var wrongCodes = 0

    fun start() = thread(name = "MusicTaste-Import", isDaemon = true) {
        while (!socket.isClosed) {
            val client = try { socket.accept() } catch (_: Exception) { break }
            try { client.use { it.soTimeout = 30_000; handle(it) } } catch (_: Exception) { /* Verbindung abgebrochen, nächster Versuch */ }
        }
    }

    fun stop() { socket.close(); clean() }

    /** Löscht auch die Begleitdateien, die SQLite beim Lesen daneben anlegt (-journal, -wal, -shm). */
    private fun clean() = SQLiteDatabase.deleteDatabase(target)

    private fun handle(client: Socket) {
        val input = client.getInputStream().buffered()
        val request = readLine(input) ?: return
        var length = 0L; var sentCode = ""
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            if (line.startsWith("content-length:", true)) length = line.substringAfter(':').trim().toLongOrNull() ?: 0
            if (line.startsWith("x-code:", true)) sentCode = line.substringAfter(':').trim()
        }
        if (request.startsWith("GET ")) return respond(client, 200, "text/html", PAGE)
        if (!request.startsWith("POST /datei")) return respond(client, 404, "text/plain", "Nicht gefunden")
        if (wrongCodes >= 5) return respond(client, 403, "text/plain", "Zu viele falsche Codes. Öffne die Seite am Fernseher neu.")
        if (sentCode != code) { wrongCodes++; return respond(client, 403, "text/plain", "Der Code stimmt nicht. Er steht auf dem Fernseher.") }
        if (length <= 0 || length > MAX_BYTES) return respond(client, 400, "text/plain", "Diese Datei passt nicht.")

        val message = try {
            target.outputStream().buffered().use { out ->
                val buffer = ByteArray(64 * 1024); var done = 0L; var shown = -1
                while (done < length) {
                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - done).toInt())
                    if (n < 0) throw IllegalStateException("Die Übertragung ist abgebrochen.")
                    out.write(buffer, 0, n); done += n
                    val percent = (done * 100 / length).toInt()
                    if (percent != shown) { shown = percent; onProgress(percent) }
                }
            }
            client.soTimeout = 0
            onFile(target)
        } catch (e: Exception) {
            return respond(client, 400, "text/plain", e.message ?: "Die Datei ließ sich nicht lesen.")
        } finally {
            clean()
        }
        respond(client, 200, "text/plain", message)
    }

    private fun readLine(input: InputStream): String? {
        val line = StringBuilder()
        while (line.length < 8192) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) return line.toString().trimEnd('\r')
            line.append(c.toChar())
        }
        return null
    }

    private fun respond(client: Socket, status: Int, type: String, body: String) {
        val bytes = body.toByteArray()
        client.getOutputStream().apply {
            write("HTTP/1.1 $status OK\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes); flush()
        }
    }

    private companion object {
        const val MAX_BYTES = 1_500_000_000L

        fun localAddress(): String? = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }.flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress

        const val PAGE = """<!doctype html><html lang="de"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>MusicTaste TV</title><style>
body{margin:0;min-height:100vh;display:grid;place-items:center;background:radial-gradient(at 80% 10%,#4a1c44,transparent 50%),#0c0a18;color:#f3f1fa;font:17px/1.5 system-ui,sans-serif}
main{width:min(520px,88vw)}h1{margin:0 0 8px;font-size:32px}p{color:#b9b4cc}code{display:block;background:#0006;padding:12px;border-radius:10px;user-select:all;color:#fff}
input,button{font:inherit;width:100%;box-sizing:border-box;margin-top:14px;padding:14px;border-radius:12px;border:1px solid #fff4;background:#fff1;color:#fff}
button{background:#fff;color:#000;font-weight:700;cursor:pointer}button:disabled{opacity:.5}#s{min-height:3em;font-weight:600}</style>
<main><h1>MusicTaste auf den Fernseher</h1><p>Wähle deine MusicTaste-Datei. Am PC liegt sie hier (kopieren und im Dateifenster einfügen):</p>
<code>%APPDATA%\MusicTaste\musictaste.sqlite</code><p>Vom Handy geht auch eine gespeicherte Sicherung.</p>
<input id="f" type="file"><input id="c" inputmode="numeric" maxlength="4" placeholder="Code vom Fernseher" autocomplete="off"><button id="b">Senden</button><p id="s" role="status"></p></main>
<script>
const $=i=>document.getElementById(i);
$('b').onclick=()=>{const f=$('f').files[0];if(!f)return $('s').textContent='Wähle zuerst eine Datei.';
const x=new XMLHttpRequest();$('b').disabled=true;x.open('POST','/datei');x.setRequestHeader('X-Code',$('c').value.trim());
x.upload.onprogress=e=>$('s').textContent=e.loaded<e.total?Math.round(e.loaded/e.total*100)+' % gesendet':'Der Fernseher liest die Datei …';
x.onload=()=>{$('s').textContent=x.responseText;$('b').disabled=false};x.onerror=()=>{$('s').textContent='Der Fernseher antwortet nicht. Ist die Seite dort noch offen?';$('b').disabled=false};x.send(f)};
</script></html>"""
    }
}
