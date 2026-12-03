package pl.planlekcji.domain

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Szczęśliwy numerek z Librusa na podany dzień (po południu Librus podaje już numerek na następny dzień szkolny). */
data class LuckyNumber(val number: Int, val day: LocalDate) {

    /** Numerek z minionego dnia już nie obowiązuje i nie jest pokazywany. */
    fun isValid(today: LocalDate): Boolean = !day.isBefore(today)

    /** Tekst do nagłówka: „12” na dziś, „jutro 12”, „pon. 12” na dalszy dzień; null, gdy numerek minął. */
    fun label(today: LocalDate): String? = when {
        !isValid(today) -> null
        day == today -> "$number"
        day == today.plusDays(1) -> "jutro $number"
        else -> day.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, POLISH).trimEnd('.') + ". $number"
    }

    private companion object {
        val POLISH: Locale = Locale.forLanguageTag("pl")
    }
}
