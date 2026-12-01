package pl.planlekcji.domain

import java.time.Duration
import java.time.LocalDateTime

/**
 * Co dzieje się „teraz” według planu. Widget, ekran „Dziś” i powiadomienia
 * pokazują to samo, bo wszystkie liczą stan tą samą funkcją [ScheduleCalculator.compute].
 */
sealed interface ScheduleState {
    /**
     * Najbliższy moment, w którym stan się zmieni (dzwonek albo północ).
     * Widget zaplanuje na ten czas alarm i przerysuje się dopiero wtedy.
     */
    val changesAt: LocalDateTime?

    /** Trwa lekcja. [next] to następna lekcja tego samego dnia (null, gdy to ostatnia). */
    data class InLesson(val lesson: Lesson, val next: Lesson?) : ScheduleState {
        override val changesAt: LocalDateTime get() = lesson.endAt

        fun progress(now: LocalDateTime): Float {
            val total = Duration.between(lesson.startAt, lesson.endAt).toMillis()
            if (total <= 0) return 1f
            val done = Duration.between(lesson.startAt, now).toMillis()
            return (done.toFloat() / total).coerceIn(0f, 1f)
        }
    }

    /** Przerwa między lekcjami tego samego dnia. */
    data class Break(val previous: Lesson, val next: Lesson) : ScheduleState {
        override val changesAt: LocalDateTime get() = next.startAt
    }

    /** Dziś są jeszcze lekcje, ale żadna się nie zaczęła. */
    data class BeforeSchool(val next: Lesson) : ScheduleState {
        override val changesAt: LocalDateTime get() = next.startAt
    }

    /**
     * Dziś nie ma już (albo w ogóle nie było) lekcji; [next] to pierwsza lekcja
     * kolejnego dnia nauki. Stan zmienia się o północy (bo „jutro” staje się „dziś”).
     */
    data class NoMoreToday(val next: Lesson, val now: LocalDateTime) : ScheduleState {
        override val changesAt: LocalDateTime
            get() = minOf(next.startAt, now.toLocalDate().plusDays(1).atStartOfDay())
    }

    /** W znanym planie nie ma żadnych przyszłych lekcji. */
    data object NothingPlanned : ScheduleState {
        override val changesAt: LocalDateTime? = null
    }
}

object ScheduleCalculator {

    /**
     * Liczy stan dla chwili [now]. Lekcja trwa od [Lesson.start] włącznie do [Lesson.end] wyłącznie,
     * czyli o 8:45 lekcja 8:00–8:45 już się skończyła. Odwołane lekcje są pomijane.
     */
    fun compute(lessons: List<Lesson>, now: LocalDateTime): ScheduleState {
        val active = lessons
            .filterNot { it.isCanceled }
            .sortedWith(compareBy({ it.startAt }, { it.number }))

        val current = active.firstOrNull { it.startAt <= now && now < it.endAt }
        if (current != null) {
            val next = active.firstOrNull { it.date == current.date && it.startAt >= current.endAt }
            return ScheduleState.InLesson(current, next)
        }

        val next = active.firstOrNull { it.startAt > now } ?: return ScheduleState.NothingPlanned
        val today = now.toLocalDate()
        if (next.date != today) return ScheduleState.NoMoreToday(next, now)

        val previous = active.lastOrNull { it.date == today && it.endAt <= now }
        return if (previous == null) {
            ScheduleState.BeforeSchool(next)
        } else {
            ScheduleState.Break(previous, next)
        }
    }
}
