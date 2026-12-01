package pl.planlekcji.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class LessonStatus {
    /** Lekcja odbywa się normalnie. */
    NORMAL,

    /** Lekcja odwołana — widoczna w planie, ale pomijana przy liczeniu „co teraz”. */
    CANCELED,

    /** Zastępstwo (inny nauczyciel, przedmiot lub sala). */
    SUBSTITUTION,
}

data class Lesson(
    val date: LocalDate,
    /** Numer lekcji w dniu (0, 1, 2, ...). */
    val number: Int,
    val start: LocalTime,
    val end: LocalTime,
    val subject: String,
    val room: String? = null,
    val teacher: String? = null,
    val status: LessonStatus = LessonStatus.NORMAL,
) {
    val startAt: LocalDateTime get() = date.atTime(start)
    val endAt: LocalDateTime get() = date.atTime(end)
    val isCanceled: Boolean get() = status == LessonStatus.CANCELED
}
