package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

class ReminderPlannerTest {

    private val day = LocalDate.of(2026, 12, 1)
    private val lead = Duration.ofMinutes(5)

    private fun lesson(number: Int, start: String, end: String, subject: String, room: String = "21", status: LessonStatus = LessonStatus.NORMAL) =
        Lesson(day, number, LocalTime.parse(start), LocalTime.parse(end), subject, room, status = status)

    private val math1 = lesson(1, "08:00", "08:45", "Matematyka")
    private val math2 = lesson(2, "08:55", "09:40", "Matematyka") // ta sama sala zaraz po — bez przypomnienia
    private val physics = lesson(3, "09:50", "10:35", "Fizyka", "104")
    private val canceled = lesson(4, "10:45", "11:30", "Historia", status = LessonStatus.CANCELED)
    private val polish = lesson(5, "11:50", "12:35", "Język polski", "14")
    private val lessons = listOf(math1, math2, physics, canceled, polish)

    private fun at(time: String) = day.atTime(LocalTime.parse(time))

    @Test
    fun `next reminder skips continuation and cancelled lessons`() {
        assertEquals(math1, ReminderPlanner.next(lessons, at("07:00"), lead))
        assertEquals(physics, ReminderPlanner.next(lessons, at("07:56"), lead))
        assertEquals(polish, ReminderPlanner.next(lessons, at("09:46"), lead))
        assertNull(ReminderPlanner.next(lessons, at("11:46"), lead))
    }

    @Test
    fun `due reminder is the lesson starting within the lead time`() {
        assertEquals(physics, ReminderPlanner.due(lessons, at("09:45"), lead))
        assertEquals(physics, ReminderPlanner.due(lessons, at("09:49"), lead))
        assertNull(ReminderPlanner.due(lessons, at("09:44"), lead))
        assertNull(ReminderPlanner.due(lessons, at("09:50"), lead))
        assertNull(ReminderPlanner.due(lessons, at("10:42"), lead)) // odwołana
    }

    @Test
    fun `short subject names`() {
        assertEquals("WF", SubjectNames.short("Wychowanie fizyczne"))
        assertEquals("J. angielski", SubjectNames.short("Język angielski"))
        assertEquals("Fizyka", SubjectNames.short("Fizyka"))
    }
}
