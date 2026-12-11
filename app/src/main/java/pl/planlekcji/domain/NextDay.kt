package pl.planlekcji.domain

import java.time.LocalDate

/** Podsumowanie następnego dnia nauki do karty „Jutro” (po ostatniej lekcji dzisiaj). */
data class NextDaySummary(
    val date: LocalDate,
    /** Wszystkie lekcje tego dnia, także odwołane. */
    val lessons: List<Lesson>,
    val first: Lesson,
    val last: Lesson,
    val substitutions: Int,
    val canceled: Int,
    val events: List<SchoolEvent>,
    val luckyNumber: Int?,
) {
    /** Lekcje, które się odbędą. */
    val count: Int get() = lessons.count { !it.isCanceled }
}

object NextDay {
    /**
     * Karta pojawia się, gdy dziś nie ma już lekcji ([ScheduleState.NoMoreToday]),
     * i opisuje dzień pierwszej kolejnej lekcji.
     */
    fun of(
        state: ScheduleState?,
        lessons: List<Lesson>,
        events: List<SchoolEvent>,
        lucky: LuckyNumber?,
    ): NextDaySummary? {
        val next = (state as? ScheduleState.NoMoreToday)?.next ?: return null
        val day = lessons.filter { it.date == next.date }.sortedWith(compareBy({ it.start }, { it.number }))
        val active = day.filterNot { it.isCanceled }
        if (active.isEmpty()) return null
        return NextDaySummary(
            date = next.date,
            lessons = day,
            first = active.first(),
            last = active.last(),
            substitutions = day.count { it.status == LessonStatus.SUBSTITUTION },
            canceled = day.count { it.isCanceled },
            events = events.filter { it.date == next.date }.sortedWith(compareBy({ !it.isTest }, { it.lessonNo ?: 99 })),
            luckyNumber = lucky?.takeIf { it.day == next.date }?.number,
        )
    }
}
