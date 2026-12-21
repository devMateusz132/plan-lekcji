package pl.planlekcji.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class HolidayGreeting { CHRISTMAS, NEW_YEAR }

/**
 * Przerwa świąteczna 2026/2027: zamiast planu lekcji aplikacja, widgety i kafelek pokazują życzenia.
 * Daty są jednorazowe, więc 4 stycznia plan wraca sam, bez aktualizacji aplikacji.
 */
object HolidayBreak {
    val START: LocalDate = LocalDate.of(2026, 12, 21)
    val BACK_TO_SCHOOL: LocalDate = LocalDate.of(2027, 1, 4)
    private val LAST_CHRISTMAS_DAY: LocalDate = LocalDate.of(2026, 12, 26)

    /** Życzenia na dany dzień: do 26 grudnia świąteczne, potem noworoczne; null poza przerwą. */
    fun greeting(date: LocalDate): HolidayGreeting? = when {
        date.isBefore(START) || !date.isBefore(BACK_TO_SCHOOL) -> null
        date.isAfter(LAST_CHRISTMAS_DAY) -> HolidayGreeting.NEW_YEAR
        else -> HolidayGreeting.CHRISTMAS
    }

    fun isActive(date: LocalDate): Boolean = greeting(date) != null

    fun daysLeft(date: LocalDate): Int = ChronoUnit.DAYS.between(date, BACK_TO_SCHOOL).toInt()
}
