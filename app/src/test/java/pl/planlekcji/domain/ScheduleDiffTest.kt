package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ScheduleDiffTest {

    private val monday = LocalDate.of(2026, 11, 30)
    private val tuesday = monday.plusDays(1)
    private val nextMonday = monday.plusDays(7)
    private val now = monday.atTime(9, 0) // w trakcie 2. lekcji w poniedziałek

    private fun lesson(
        date: LocalDate,
        number: Int,
        subject: String,
        room: String? = "21",
        teacher: String? = "A. Nowak",
        status: LessonStatus = LessonStatus.NORMAL,
    ): Lesson {
        val start = LocalTime.of(8, 0).plusMinutes((number - 1) * 55L)
        return Lesson(date, number, start, start.plusMinutes(45), subject, room, teacher, status)
    }

    private val old = listOf(
        lesson(monday, 1, "Matematyka"),
        lesson(monday, 2, "Fizyka"),
        lesson(monday, 3, "Historia"),
        lesson(tuesday, 1, "Chemia"),
        lesson(tuesday, 2, "Biologia"),
        lesson(tuesday, 3, "WF"),
    )

    @Test
    fun `no changes when plans are equal`() {
        assertTrue(ScheduleDiff.compute(old, old, now).isEmpty())
    }

    @Test
    fun `detects cancellation, substitution, room change, added and removed`() {
        val new = listOf(
            lesson(monday, 1, "Matematyka"),
            lesson(monday, 2, "Fizyka"),
            lesson(monday, 3, "Historia", status = LessonStatus.CANCELED),
            lesson(tuesday, 1, "Chemia", room = "105"),
            lesson(tuesday, 2, "Geografia", teacher = "M. Pawlak", status = LessonStatus.SUBSTITUTION),
            // WF zniknął, za to doszła 4. lekcja
            lesson(tuesday, 4, "Informatyka", room = "203"),
        )
        val changes = ScheduleDiff.compute(old, new, now)
        assertEquals(5, changes.size)
        assertTrue(changes[0] is ScheduleChange.Canceled)
        assertTrue(changes[1] is ScheduleChange.RoomChanged)
        assertTrue(changes[2] is ScheduleChange.Substitution)
        assertTrue(changes[3] is ScheduleChange.Removed)
        assertTrue(changes[4] is ScheduleChange.Added)
    }

    @Test
    fun `finished lessons and past days are ignored`() {
        val new = old.map { if (it.date == monday && it.number == 1) it.copy(room = "999") else it }
        assertTrue(ScheduleDiff.compute(old, new, now).isEmpty())
    }

    @Test
    fun `first download of a new week is not a change`() {
        val new = old + lesson(nextMonday, 1, "Matematyka")
        assertTrue(ScheduleDiff.compute(old, new, now).isEmpty())
    }

    @Test
    fun `cancelled plus substitution in the same slot counts as substitution`() {
        val new = old.filterNot { it.date == tuesday && it.number == 2 } + listOf(
            lesson(tuesday, 2, "Biologia", status = LessonStatus.CANCELED),
            lesson(tuesday, 2, "Język polski", teacher = "B. Kowalska", status = LessonStatus.SUBSTITUTION),
        )
        val change = ScheduleDiff.compute(old, new, now).single()
        assertTrue(change is ScheduleChange.Substitution)
        assertEquals("Język polski", (change as ScheduleChange.Substitution).new.subject)
    }

    @Test
    fun `restored lesson is reported as added`() {
        val canceledOld = old.map { if (it.date == tuesday && it.number == 3) it.copy(status = LessonStatus.CANCELED) else it }
        val change = ScheduleDiff.compute(canceledOld, old, now).single()
        assertTrue(change is ScheduleChange.Added)
    }

    @Test
    fun `texts are readable`() {
        val today = monday
        assertEquals("Dziś", ChangeText.day(monday, today))
        assertEquals("Jutro", ChangeText.day(tuesday, today))
        assertEquals("Czw 3.12", ChangeText.day(LocalDate.of(2026, 12, 3), today))
        assertEquals("Zmiany w planie (3)", ChangeText.title(3))

        val canceled = ScheduleChange.Canceled(lesson(tuesday, 3, "WF", status = LessonStatus.CANCELED))
        assertEquals("Jutro, lekcja 3: WF odwołana", ChangeText.line(canceled, today))

        val room = ScheduleChange.RoomChanged(lesson(tuesday, 1, "Chemia"), lesson(tuesday, 1, "Chemia", room = "105"))
        assertEquals("Jutro, lekcja 1: Chemia w sali 105 (było 21)", ChangeText.line(room, today))

        val sub = ScheduleChange.Substitution(
            lesson(tuesday, 2, "Biologia"),
            lesson(tuesday, 2, "Geografia", teacher = "M. Pawlak", status = LessonStatus.SUBSTITUTION),
        )
        assertEquals("Jutro, lekcja 2: zastępstwo — Geografia, M. Pawlak (było: Biologia)", ChangeText.line(sub, today))
    }
}
