package pl.planlekcji.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Szybkie sprawdzanie zmian w dni z lekcjami (poza zwykłą synchronizacją co godzinę):
 * - rano, od 6:30, ale najwyżej półtorej godziny przed pierwszą lekcją, co 10 minut
 *   (wtedy szkoły najczęściej wpisują zastępstwa i odwołane lekcje),
 * - 2 minuty po każdym dzwonku na przerwę i po ostatniej lekcji.
 * Każde sprawdzenie pobiera tylko bieżący tydzień planu, więc to jedno-dwa małe zapytania.
 */
object QuickSyncPlanner {
    val MORNING_FROM: LocalTime = LocalTime.of(6, 30)
    val MORNING_WINDOW: Duration = Duration.ofMinutes(90)
    val MORNING_EVERY: Duration = Duration.ofMinutes(10)
    val AFTER_BELL: Duration = Duration.ofMinutes(2)

    /** Najbliższe sprawdzenie po chwili [now] (szuka do tygodnia naprzód) albo null, gdy brak lekcji. */
    fun next(lessons: List<Lesson>, now: LocalDateTime): LocalDateTime? {
        val byDate = lessons.groupBy { it.date }
        for (offset in 0L..7L) {
            val date = now.toLocalDate().plusDays(offset)
            val day = byDate[date] ?: continue
            slots(date, day).firstOrNull { it.isAfter(now) }?.let { return it }
        }
        return null
    }

    /** Wszystkie sprawdzenia danego dnia, rosnąco. */
    fun slots(date: LocalDate, day: List<Lesson>): List<LocalDateTime> {
        if (day.isEmpty()) return emptyList()
        val first = day.minOf { it.startAt }
        val windowStart = maxOf(date.atTime(MORNING_FROM), first.minus(MORNING_WINDOW))
        val morning = generateSequence(windowStart) { it.plus(MORNING_EVERY) }.takeWhile { it.isBefore(first) }.toList()
        val bells = day.map { it.endAt.plus(AFTER_BELL) }
        return (morning + bells).distinct().sorted()
    }
}
