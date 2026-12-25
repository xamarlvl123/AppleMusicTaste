package de.musictaste.tv.logic

import java.text.Normalizer
import java.util.Locale

/**
 * Schlüssel für „derselbe Song“ und „dasselbe Album“.
 *
 * Welches Problem löst das? Ein Song hat in Apple Music mehrere IDs (Album, Deluxe, Single, deine Mediathek) und in
 * MusicTaste wieder eine andere (Spotify). Über die ID ließe sich nichts zuordnen. Darum vergleichen wir
 * „erster Künstler | Titel“ in vereinfachter Schreibweise. Die Regeln sind dieselben wie in MusicTaste
 * (src/shared/normalize.ts und friendRatings.ts). Wer sie ändert, muss sie dort auch ändern.
 */
object Keys {
    private val FEAT_BRACKETS = Regex("""[(\[][^)\]]*\b(feat|ft|featuring|with)\b[^)\]]*[)\]]""")
    private val FEAT_DASH = Regex("""\s[-–]\s*(feat|ft|featuring)\.?\s.*$""")
    private val FEAT_PLAIN = Regex("""\s+(feat\.|ft\.|featuring)\s.*$""")
    private val REMASTER_DASH = Regex("""\s[-–]\s*[^-–]*\bremaster(ed)?\b.*$""")
    private val REMASTER_BRACKETS = Regex("""[(\[][^)\]]*\bremaster(ed)?\b[^)\]]*[)\]]""")
    private val NOT_ASCII_WORD = Regex("""[^a-z0-9]+""")
    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val ACCENTS = Regex("""[\u0300-\u036f]""")
    private val ARTIST_SPLIT = Regex("""\s*(?:,|;|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b)\s*""", RegexOption.IGNORE_CASE)
    private val SINGLE_EP = Regex("""\s+[-–]\s+(single|ep)$""", RegexOption.IGNORE_CASE)
    private val BRACKETS = Regex("""[(\[][^)\]]*[)\]]""")
    private val LAST_DASH = Regex("""\s+[-–]\s+[^-–]*$""")
    private val EDITION = Regex(
        """\b(deluxe|edition|version|remaster(ed)?|expanded|anniversary|bonus|explicit|clean|special|collector'?s?|super|complete|reissue|platinum|extended)\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun lower(s: String) = s.lowercase(Locale.ROOT)

    fun stripAccents(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(ACCENTS, "").replace("ß", "ss")

    private fun trimTitle(s: String): String =
        stripAccents(lower(s))
            .replace(FEAT_BRACKETS, " ")
            .replace(FEAT_DASH, " ")
            .replace(FEAT_PLAIN, " ")
            .replace(REMASTER_DASH, " ")
            .replace(REMASTER_BRACKETS, " ")
            .replace("&", " and ")

    fun normalizeTitle(s: String): String = trimTitle(s).replace(NOT_ASCII_WORD, " ").trim()

    /** Wie [normalizeTitle], behält aber Buchstaben jeder Schrift (Koreanisch, Japanisch …). */
    fun unicodeTitle(s: String): String =
        trimTitle(Normalizer.normalize(s, Normalizer.Form.NFKC)).replace(NOT_WORD, " ").trim()

    fun normalizeArtist(s: String): String =
        stripAccents(lower(s)).replace(Regex("""^the\s+"""), "").replace("&", " and ").replace(NOT_ASCII_WORD, " ").trim()

    /** „A, B feat. C“ → „A“ */
    fun primaryArtist(s: String): String = s.split(ARTIST_SPLIT, limit = 2).first().trim()

    private fun artistPart(artist: String): String =
        primaryArtist(artist).let { a -> normalizeArtist(a).ifEmpty { unicodeTitle(a) } }

    fun song(artist: String, title: String): String =
        artistPart(artist) + "|" + normalizeTitle(title).ifEmpty { unicodeTitle(title) }

    /** „LONG.LIVE.A$AP (Deluxe Version)“ und „LONG.LIVE.A$AP“ sind dasselbe Album. */
    fun album(artist: String, name: String): String {
        var t = name.trim().replace(SINGLE_EP, "")
        t = t.replace(BRACKETS) { m -> if (EDITION.containsMatchIn(m.value)) " " else m.value }
        t = t.replace(LAST_DASH) { m -> if (EDITION.containsMatchIn(m.value)) " " else m.value }
        return artistPart(artist) + "|" + normalizeTitle(t).ifEmpty { unicodeTitle(t) }
    }

    /** Ein Schlüssel ohne Künstler oder Titel würde fremde Songs zusammenwerfen. */
    fun isUsable(key: String): Boolean {
        val bar = key.indexOf('|')
        return bar > 0 && bar < key.length - 1
    }
}
