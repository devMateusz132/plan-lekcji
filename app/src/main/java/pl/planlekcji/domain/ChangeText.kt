package pl.planlekcji.domain

import java.time.LocalDate

/** Krótkie polskie opisy zmian do powiadomienia. */
object ChangeText {
    private val shortDays = listOf("pon", "wt", "śr", "czw", "pt", "sob", "nie")

    fun title(count: Int): String = if (count == 1) "Zmiana w planie" else "Zmiany w planie ($count)"

    fun line(change: ScheduleChange, today: LocalDate): String {
        val prefix = "${day(change.date, today)}, lekcja ${change.number}: "
        return prefix + when (change) {
            is ScheduleChange.Canceled -> "${change.lesson.subject} odwołana"
            is ScheduleChange.Substitution -> {
                val who = listOfNotNull(change.new.subject, change.new.teacher).joinToString(", ")
                val was = if (change.old.subject != change.new.subject) " (było: ${change.old.subject})" else ""
                "zastępstwo — $who$was"
            }
            is ScheduleChange.RoomChanged ->
                "${change.new.subject} w sali ${change.new.room ?: "?"}" +
                    (change.old.room?.let { " (było $it)" } ?: "")
            is ScheduleChange.Added -> "dodana lekcja — ${change.lesson.subject}" +
                (change.lesson.room?.let { ", sala $it" } ?: "")
            is ScheduleChange.Removed -> "${change.lesson.subject} usunięta z planu"
        }
    }

    fun day(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Dziś"
        today.plusDays(1) -> "Jutro"
        else -> shortDays[date.dayOfWeek.value - 1].replaceFirstChar { it.uppercase() } +
            " ${date.dayOfMonth}.${date.monthValue}"
    }
}
