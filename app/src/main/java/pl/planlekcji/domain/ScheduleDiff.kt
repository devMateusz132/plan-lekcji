package pl.planlekcji.domain

import java.time.LocalDate
import java.time.LocalDateTime

/** Zmiana w planie wykryta po synchronizacji (porównanie starego i nowego planu). */
sealed interface ScheduleChange {
    val date: LocalDate
    val number: Int

    data class Canceled(val lesson: Lesson) : ScheduleChange {
        override val date get() = lesson.date
        override val number get() = lesson.number
    }

    /** Inny przedmiot lub nauczyciel w tym samym miejscu planu (zwykle zastępstwo). */
    data class Substitution(val old: Lesson, val new: Lesson) : ScheduleChange {
        override val date get() = new.date
        override val number get() = new.number
    }

    data class RoomChanged(val old: Lesson, val new: Lesson) : ScheduleChange {
        override val date get() = new.date
        override val number get() = new.number
    }

    /** Nowa lekcja albo przywrócona po odwołaniu. */
    data class Added(val lesson: Lesson) : ScheduleChange {
        override val date get() = lesson.date
        override val number get() = lesson.number
    }

    data class Removed(val lesson: Lesson) : ScheduleChange {
        override val date get() = lesson.date
        override val number get() = lesson.number
    }
}

object ScheduleDiff {

    /**
     * Porównuje plan przed i po synchronizacji. Bierze pod uwagę tylko dni, które były już
     * w starym planie (pierwsze pobranie nowego tygodnia to nie „zmiana”), i tylko lekcje,
     * które jeszcze się nie skończyły.
     */
    fun compute(old: List<Lesson>, new: List<Lesson>, now: LocalDateTime): List<ScheduleChange> {
        val knownDays = old.map { it.date }.toSet()
        val oldSlots = slots(old)
        val newSlots = slots(new)
        val keys = (oldSlots.keys + newSlots.keys)
            .filter { (date, _) -> date in knownDays && !date.isBefore(now.toLocalDate()) }
            .sortedWith(compareBy({ it.first }, { it.second }))

        return keys.mapNotNull { key ->
            val before = oldSlots[key]
            val after = newSlots[key]
            val reference = after ?: before ?: return@mapNotNull null
            if (!reference.endAt.isAfter(now)) return@mapNotNull null
            when {
                before == null -> after?.takeUnless { it.isCanceled }?.let { ScheduleChange.Added(it) }
                after == null -> before.takeUnless { it.isCanceled }?.let { ScheduleChange.Removed(it) }
                !before.isCanceled && after.isCanceled -> ScheduleChange.Canceled(after)
                before.isCanceled && !after.isCanceled -> ScheduleChange.Added(after)
                after.isCanceled -> null
                after.subject != before.subject || after.teacher != before.teacher ->
                    ScheduleChange.Substitution(before, after)
                after.room != before.room -> ScheduleChange.RoomChanged(before, after)
                else -> null
            }
        }
    }

    /**
     * Jedna „efektywna” lekcja na miejsce w planie (dzień + numer). Librus potrafi podać
     * w jednym miejscu lekcję odwołaną i zastępstwo — wtedy liczy się ta, która się odbędzie.
     */
    private fun slots(lessons: List<Lesson>): Map<Pair<LocalDate, Int>, Lesson> =
        lessons.groupBy { it.date to it.number }
            .mapValues { (_, entries) -> entries.firstOrNull { !it.isCanceled } ?: entries.first() }
}
