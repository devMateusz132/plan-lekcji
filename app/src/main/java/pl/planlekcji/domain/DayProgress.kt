package pl.planlekcji.domain

import java.time.Duration
import java.time.LocalDateTime

/**
 * Dzień szkolny jako pasek postępu: od początku pierwszej do końca ostatniej lekcji.
 * Lekcje to segmenty w kolorze przedmiotu, przerwy — segmenty bez lekcji.
 */
data class DayProgress(
    val start: LocalDateTime,
    val end: LocalDateTime,
    val segments: List<Segment>,
    val elapsedMinutes: Int,
) {
    data class Segment(val minutes: Int, val lesson: Lesson?)

    val totalMinutes: Int get() = segments.sumOf { it.minutes }

    companion object {
        /** Null, gdy dziś nie ma (nieodwołanych) lekcji. */
        fun of(lessons: List<Lesson>, now: LocalDateTime): DayProgress? {
            val day = now.toLocalDate()
            val active = lessons.filter { it.date == day && !it.isCanceled }.sortedBy { it.start }
            if (active.isEmpty()) return null

            val segments = mutableListOf<Segment>()
            var cursor = active.first().start
            for (lesson in active) {
                if (lesson.start > cursor) segments += Segment(minutes(cursor, lesson.start), null)
                // Nakładające się wpisy (np. zastępstwo w tym samym czasie) liczymy raz.
                val from = maxOf(lesson.start, cursor)
                if (lesson.end > from) {
                    segments += Segment(minutes(from, lesson.end), lesson)
                    cursor = lesson.end
                }
            }
            val start = day.atTime(active.first().start)
            val end = day.atTime(cursor)
            val total = segments.sumOf { it.minutes }
            val elapsed = Duration.between(start, now).toMinutes().toInt().coerceIn(0, total)
            return DayProgress(start, end, segments, elapsed)
        }

        private fun minutes(from: java.time.LocalTime, to: java.time.LocalTime): Int =
            Duration.between(from, to).toMinutes().toInt()
    }
}
