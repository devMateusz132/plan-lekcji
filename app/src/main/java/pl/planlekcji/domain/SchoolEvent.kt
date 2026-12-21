package pl.planlekcji.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Wpis z terminarza Librusa: sprawdzian, kartkówka, wycieczka, zadanie i inne. */
data class SchoolEvent(
    val id: String,
    val date: LocalDate,
    /** Numer lekcji, na której jest wpis (null, gdy nauczyciel go nie podał). */
    val lessonNo: Int?,
    val subject: String?,
    /** Kategoria ze słownika szkoły, np. „sprawdzian”, „kartkówka”. */
    val category: String,
    val content: String,
    val addedAt: LocalDateTime?,
) {
    val isTest: Boolean get() = SchoolEvents.isTest(category)

    /** Wpis dotyczy tej lekcji: ten sam dzień i numer lekcji, a bez numeru ten sam przedmiot. */
    fun matches(lesson: Lesson): Boolean =
        date == lesson.date && if (lessonNo != null) lessonNo == lesson.number else subject != null && subject == lesson.subject

    /** „Sprawdzian” z wielkiej litery. */
    val categoryLabel: String get() = category.replaceFirstChar { it.uppercase() }
}

object SchoolEvents {
    private val testWords = listOf("sprawdzian", "kartków", "kartkow", "klasów", "klasow", "praca klasowa", "test", "egzamin")

    /** Kategorie, o których przypominamy i które wyróżniamy w planie. */
    fun isTest(category: String): Boolean {
        val lower = category.lowercase()
        return testWords.any { it in lower }
    }

    /** Wpisy od [today] w kolejności dat i lekcji. */
    fun upcoming(events: List<SchoolEvent>, today: LocalDate): List<SchoolEvent> =
        events.filter { !it.date.isBefore(today) }.sortedWith(compareBy({ it.date }, { it.lessonNo ?: 99 }, { it.subject }))

    /**
     * Najbliższy sprawdzian lub kartkówka. Dzisiejszy znika, gdy jego lekcja się skończy
     * (a bez pasującej lekcji: po ostatniej lekcji dnia).
     */
    fun nextTest(events: List<SchoolEvent>, lessons: List<Lesson>, now: LocalDateTime): SchoolEvent? {
        val today = now.toLocalDate()
        val todayLessons = lessons.filter { it.date == today }
        return upcoming(events, today).firstOrNull { event ->
            if (!event.isTest) return@firstOrNull false
            if (event.date != today) return@firstOrNull true
            val relevant = todayLessons.filter(event::matches).ifEmpty { todayLessons }
            relevant.isEmpty() || relevant.any { it.endAt.isAfter(now) }
        }
    }

    /** Godzina przypomnienia dzień przed sprawdzianem. */
    val REMINDER_TIME: LocalTime = LocalTime.of(18, 0)

    /** Najbliższe przypomnienie „jutro sprawdzian” po chwili [now] albo null. */
    fun nextReminder(events: List<SchoolEvent>, now: LocalDateTime): LocalDateTime? =
        events.filter { it.isTest }
            .map { it.date.minusDays(1).atTime(REMINDER_TIME) }
            .filter { it.isAfter(now) }
            .minOrNull()

    /** Sprawdziany na jutro, o których trzeba przypomnieć teraz (po 18:00). */
    fun dueReminders(events: List<SchoolEvent>, now: LocalDateTime): List<SchoolEvent> {
        if (now.toLocalTime().isBefore(REMINDER_TIME.minusMinutes(1))) return emptyList()
        val tomorrow = now.toLocalDate().plusDays(1)
        return events.filter { it.isTest && it.date == tomorrow }.sortedBy { it.lessonNo ?: 99 }
    }

    /** Wpisy, których nie było przy poprzedniej synchronizacji, tylko dzisiejsze i przyszłe. */
    fun added(previousIds: Set<String>, current: List<SchoolEvent>, today: LocalDate): List<SchoolEvent> =
        upcoming(current.filter { it.id !in previousIds }, today)
}
