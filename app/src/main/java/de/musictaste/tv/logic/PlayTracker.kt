package de.musictaste.tv.logic

/**
 * Erkennt, wann ein Song als „gehört“ zählt.
 *
 * Welches Problem löst das? Wer nur durchschaltet, soll keine Wiedergaben sammeln. Regel wie in MusicTaste:
 * mindestens 30 Sekunden, bei kurzen Songs die halbe Länge. Vorspulen zählt nicht als Hörzeit.
 */
class PlayTracker(private val onPlay: (key: String, startedAt: Long, listenedMs: Long) -> Unit) {
    private var key: String? = null
    private var startedAt = 0L
    private var listened = 0L
    private var lastPos = 0L
    private var lastAt = 0L
    private var wasPlaying = false
    private var counted = false

    /** Längstes Stück, das am Stück lief: Beweis im Techniktest, dass mehr als die 30-Sekunden-Hörprobe läuft. */
    var longestMs = 0L
        private set

    fun observe(newKey: String?, positionMs: Long, durationMs: Long, playing: Boolean, now: Long) {
        // Derselbe Song beginnt von vorn (Wiederholen): das ist eine neue Wiedergabe.
        val restarted = newKey == key && counted && positionMs < 5_000 && lastPos > 30_000
        if (newKey != key || restarted) {
            key = newKey
            startedAt = now
            listened = 0
            counted = false
        } else if (wasPlaying) {
            val byClock = now - lastAt
            val byPosition = positionMs - lastPos
            // Beide Uhren müssen vorangehen: Spulen bewegt nur die Position, Puffern nur die Wanduhr.
            listened += minOf(byClock, byPosition).coerceAtLeast(0)
        }
        lastPos = positionMs
        lastAt = now
        wasPlaying = playing
        longestMs = maxOf(longestMs, listened)

        val k = key ?: return
        val need = if (durationMs > 0) minOf(30_000L, durationMs / 2) else 30_000L
        if (!counted && listened >= need) {
            counted = true
            onPlay(k, startedAt, listened)
        }
    }
}
