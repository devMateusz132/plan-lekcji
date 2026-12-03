package pl.planlekcji.domain

/**
 * Sale przypisane przez ucznia do przedmiotów (Ustawienia - Sale przedmiotów).
 *
 * Przypisana sala zastępuje salę z Librusa w zwykłych i odwołanych lekcjach.
 * W zastępstwie wygrywa sala z Librusa, bo to ona mówi, gdzie lekcja faktycznie się odbędzie;
 * przypisana sala trafia tam tylko wtedy, gdy Librus żadnej nie podał.
 */
object RoomAssignments {

    /** Klucz porównania nazw przedmiotów: bez spacji na brzegach i bez wielkości liter. */
    fun key(subject: String): String = subject.trim().lowercase()

    /** Sala wpisana przez ucznia: bez spacji na brzegach, pusta oznacza brak przypisania. */
    fun normalizeRoom(room: String): String? = room.trim().takeIf { it.isNotEmpty() }

    fun apply(lessons: List<Lesson>, assignments: Map<String, String>): List<Lesson> {
        if (assignments.isEmpty()) return lessons
        val byKey = assignments.entries.associate { (subject, room) -> key(subject) to room }
        return lessons.map { lesson ->
            val assigned = byKey[key(lesson.subject)] ?: return@map lesson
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
