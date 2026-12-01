package pl.planlekcji.domain

import java.time.Duration
import java.time.LocalDateTime

/** Kiedy przypomnieć o lekcji („Za 5 min: Fizyka, sala 104”). */
object ReminderPlanner {

    /** Najbliższa lekcja, której przypomnienie jest jeszcze przed nami. */
    fun next(lessons: List<Lesson>, now: LocalDateTime, lead: Duration): Lesson? =
        candidates(lessons).firstOrNull { it.startAt.minus(lead).isAfter(now) }

    /** Lekcja, o której trzeba przypomnieć właśnie teraz (czas przypomnienia minął, lekcja się nie zaczęła). */
    fun due(lessons: List<Lesson>, now: LocalDateTime, lead: Duration): Lesson? =
        candidates(lessons).firstOrNull { !it.startAt.minus(lead).isAfter(now) && now.isBefore(it.startAt) }

    /**
     * Lekcje warte przypomnienia: bez odwołanych i bez drugiej części „dwugodzinnej” lekcji
     * (ten sam przedmiot w tej samej sali zaraz po poprzedniej — przecież już tam siedzisz).
     */
    internal fun candidates(lessons: List<Lesson>): List<Lesson> {
        val active = lessons.filterNot { it.isCanceled }.sortedBy { it.startAt }
        return active.filterIndexed { index, lesson ->
            val previous = active.getOrNull(index - 1) ?: return@filterIndexed true
            val continuation = previous.date == lesson.date &&
                previous.subject == lesson.subject &&
                previous.room == lesson.room &&
                !previous.endAt.isBefore(lesson.startAt.minusMinutes(20))
            !continuation
        }
    }

    fun key(lesson: Lesson): String = "${lesson.date}|${lesson.number}|${lesson.start}"
}
