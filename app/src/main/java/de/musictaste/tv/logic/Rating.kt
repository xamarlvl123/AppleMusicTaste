package de.musictaste.tv.logic

import java.util.Locale
import kotlin.math.roundToInt

/** Farbgruppen der Bewertungen: 10 Gold, 8–9 Grün, 5–7 Blau, darunter Gelb, Orange, Rot. */
enum class RatingColor { GOLD, GREEN, BLUE, YELLOW, ORANGE, RED, NONE }

object Rating {
    val RANGE = 1..10

    /** Albumschnitte wie 7,6 werden nur für die Farbe gerundet. */
    fun color(value: Double?): RatingColor = when (value?.roundToInt()) {
        null -> RatingColor.NONE
        in 10..Int.MAX_VALUE -> RatingColor.GOLD
        8, 9 -> RatingColor.GREEN
        5, 6, 7 -> RatingColor.BLUE
        4 -> RatingColor.YELLOW
        3 -> RatingColor.ORANGE
        1, 2 -> RatingColor.RED
        else -> RatingColor.NONE
    }

    fun color(value: Int?): RatingColor = color(value?.toDouble())

    /** Schnitt der bewerteten Songs mit einer Nachkommastelle, oder null, wenn noch keiner bewertet ist. */
    fun average(ratings: Collection<Int?>): Double? {
        val real = ratings.filterNotNull().filter { it in RANGE }
        if (real.isEmpty()) return null
        return (real.average() * 10).roundToInt() / 10.0
    }

    /** 8.4 → „8,4“, 9.0 → „9“ */
    fun format(value: Double?): String = when {
        value == null -> "–"
        value % 1.0 == 0.0 -> value.toInt().toString()
        else -> String.format(Locale.GERMAN, "%.1f", value)
    }
}
