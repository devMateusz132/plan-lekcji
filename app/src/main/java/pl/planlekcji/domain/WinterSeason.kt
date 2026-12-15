package pl.planlekcji.domain

import java.time.LocalDate
import java.time.Month

/**
 * Sezon efektów zimowych: od 1 grudnia do końca lutego. Ferie zimowe we wszystkich
 * województwach kończą się najpóźniej z końcem lutego, więc później śnieg już nie pada.
 */
object WinterSeason {
    fun isActive(date: LocalDate): Boolean =
        date.month == Month.DECEMBER || date.month == Month.JANUARY || date.month == Month.FEBRUARY
}
