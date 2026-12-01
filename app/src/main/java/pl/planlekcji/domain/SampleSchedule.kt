package pl.planlekcji.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Przykładowy plan do testów i do pierwszego uruchomienia, zanim podłączymy Librusa. */
object SampleSchedule {

    /** Typowe dzwonki: 45 min lekcji, przerwy 10 min, po 4. lekcji długa przerwa 20 min. */
    val bells: List<Pair<LocalTime, LocalTime>> = listOf(
        "08:00" to "08:45",
        "08:55" to "09:40",
        "09:50" to "10:35",
        "10:45" to "11:30",
        "11:50" to "12:35",
        "12:45" to "13:30",
        "13:40" to "14:25",
        "14:35" to "15:20",
    ).map { (s, e) -> LocalTime.parse(s) to LocalTime.parse(e) }

    private data class Slot(val subject: String, val room: String, val teacher: String)

    private val week: Map<DayOfWeek, List<Slot>> = mapOf(
        DayOfWeek.MONDAY to listOf(
            Slot("Matematyka", "21", "A. Nowak"),
            Slot("Język polski", "14", "B. Kowalska"),
            Slot("Fizyka", "104", "C. Wiśniewski"),
            Slot("Język angielski", "8", "D. Wójcik"),
            Slot("Historia", "12", "E. Kamińska"),
            Slot("Wychowanie fizyczne", "sala gim.", "F. Lewandowski"),
        ),
        DayOfWeek.TUESDAY to listOf(
            Slot("Chemia", "105", "G. Zielińska"),
            Slot("Matematyka", "21", "A. Nowak"),
            Slot("Matematyka", "21", "A. Nowak"),
            Slot("Biologia", "106", "H. Szymańska"),
            Slot("Język polski", "14", "B. Kowalska"),
            Slot("Informatyka", "203", "I. Woźniak"),
            Slot("Język niemiecki", "9", "J. Dąbrowska"),
        ),
        DayOfWeek.WEDNESDAY to listOf(
            Slot("Geografia", "17", "K. Kozłowski"),
            Slot("Język angielski", "8", "D. Wójcik"),
            Slot("Fizyka", "104", "C. Wiśniewski"),
            Slot("Wychowanie fizyczne", "sala gim.", "F. Lewandowski"),
            Slot("Godzina wychowawcza", "21", "A. Nowak"),
        ),
        DayOfWeek.THURSDAY to listOf(
            Slot("Język polski", "14", "B. Kowalska"),
            Slot("Język polski", "14", "B. Kowalska"),
            Slot("Matematyka", "21", "A. Nowak"),
            Slot("Historia", "12", "E. Kamińska"),
            Slot("Chemia", "105", "G. Zielińska"),
            Slot("Język niemiecki", "9", "J. Dąbrowska"),
            Slot("Religia / Etyka", "3", "L. Jankowski"),
        ),
        DayOfWeek.FRIDAY to listOf(
            Slot("Biologia", "106", "H. Szymańska"),
            Slot("Język angielski", "8", "D. Wójcik"),
            Slot("Wiedza o społeczeństwie", "12", "E. Kamińska"),
            Slot("Matematyka", "21", "A. Nowak"),
            Slot("Wychowanie fizyczne", "sala gim.", "F. Lewandowski"),
        ),
    )

    fun forWeeks(monday: LocalDate, weeks: Int): List<Lesson> = buildList {
        for (offset in 0 until weeks * 7) {
            val date = monday.plusDays(offset.toLong())
            val slots = week[date.dayOfWeek] ?: continue
            slots.forEachIndexed { index, slot ->
                val (start, end) = bells[index]
                // Dla pokazania wyglądu: w środę 3. lekcja odwołana, w czwartek 4. to zastępstwo.
                val status = when {
                    date.dayOfWeek == DayOfWeek.WEDNESDAY && index == 2 -> LessonStatus.CANCELED
                    date.dayOfWeek == DayOfWeek.THURSDAY && index == 3 -> LessonStatus.SUBSTITUTION
                    else -> LessonStatus.NORMAL
                }
                add(
                    Lesson(
                        date = date,
                        number = index + 1,
                        start = start,
                        end = end,
                        subject = slot.subject,
                        room = slot.room,
                        teacher = if (status == LessonStatus.SUBSTITUTION) "M. Pawlak" else slot.teacher,
                        status = status,
                    ),
                )
            }
        }
    }
}
