package pl.planlekcji.domain

import java.time.DayOfWeek

/**
 * Sale przypisane przez ucznia do jednego przedmiotu.
 *
 * [everyDay] obowiązuje w każdy dzień, a [byDay] nadpisuje ją w wybrane dni tygodnia
 * (np. matematyka w poniedziałek w 107, w środę w 207). Sale nie zmieniają się z tygodnia na tydzień.
 */
data class SubjectRooms(
    val everyDay: String? = null,
    val byDay: Map<DayOfWeek, String> = emptyMap(),
) {
    fun roomOn(day: DayOfWeek): String? = byDay[day] ?: everyDay
    val isEmpty: Boolean get() = everyDay == null && byDay.isEmpty()
}

/**
 * Sale przypisane w ustawieniach (Ustawienia - Sale przedmiotów).
 *
 * Kolejność: sala z danego dnia tygodnia, potem sala na każdy dzień, a bez przypisania sala z Librusa.
 * W zastępstwie wygrywa sala z Librusa, bo to ona mówi, gdzie lekcja faktycznie się odbędzie;
 * przypisana sala trafia tam tylko wtedy, gdy Librus żadnej nie podał.
 */
object RoomAssignments {

    /** Klucz porównania nazw przedmiotów: bez spacji na brzegach i bez wielkości liter. */
    fun key(subject: String): String = subject.trim().lowercase()

    /** Sala wpisana przez ucznia: bez spacji na brzegach, pusta oznacza brak przypisania. */
    fun normalizeRoom(room: String): String? = room.trim().takeIf { it.isNotEmpty() }

    fun apply(lessons: List<Lesson>, assignments: Map<String, SubjectRooms>): List<Lesson> {
        if (assignments.isEmpty()) return lessons
        val byKey = assignments.mapKeys { (subject, _) -> key(subject) }
        return lessons.map { lesson ->
            val assigned = byKey[key(lesson.subject)]?.roomOn(lesson.date.dayOfWeek) ?: return@map lesson
            val keepLibrus = lesson.status == LessonStatus.SUBSTITUTION && lesson.room != null
            if (keepLibrus || lesson.room == assigned) lesson else lesson.copy(room = assigned)
        }
    }

    /** Sortowanie sal „po ludzku”: 6, 107, 205, 305, F1-110 (liczby rosnąco, potem reszta). */
    val roomOrder: Comparator<String> = Comparator { a, b ->
        val na = a.toIntOrNull()
        val nb = b.toIntOrNull()
        when {
            na != null && nb != null -> na.compareTo(nb)
            na != null -> -1
            nb != null -> 1
            else -> a.compareTo(b, ignoreCase = true)
        }
    }
}
