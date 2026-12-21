package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class SchoolEventsTest {
    private val today = LocalDate.of(2026, 12, 10)

    private fun event(id: String, date: LocalDate, category: String = "sprawdzian", lessonNo: Int? = 3, subject: String? = "Matematyka") =
        SchoolEvent(id, date, lessonNo, subject, category, "Funkcje", null)

    @Test
    fun recognizesTests() {
        assertTrue(SchoolEvents.isTest("Sprawdzian"))
        assertTrue(SchoolEvents.isTest("kartkówka"))
        assertTrue(SchoolEvents.isTest("praca klasowa"))
        assertFalse(SchoolEvents.isTest("wycieczka"))
    }

    @Test
    fun matchesLessonByNumberOrSubject() {
        val lesson = Lesson(today, 3, LocalTime.of(9, 50), LocalTime.of(10, 35), "Matematyka")
        assertTrue(event("1", today).matches(lesson))
        assertFalse(event("2", today, lessonNo = 4).matches(lesson))
        assertTrue(event("3", today, lessonNo = null).matches(lesson))
        assertFalse(event("4", today.plusDays(1)).matches(lesson))
    }

    @Test
    fun reminderEveningBefore() {
        val events = listOf(event("1", today.plusDays(2)), event("2", today.plusDays(1), category = "wycieczka"))
        assertEquals(today.plusDays(1).atTime(18, 0), SchoolEvents.nextReminder(events, today.atTime(12, 0)))
        assertNull(SchoolEvents.nextReminder(events, today.plusDays(1).atTime(18, 30)))
    }

    @Test
    fun dueRemindersOnlyAfterSixPm() {
        val events = listOf(event("1", today.plusDays(1)))
        assertTrue(SchoolEvents.dueReminders(events, today.atTime(12, 0)).isEmpty())
        assertEquals(1, SchoolEvents.dueReminders(events, today.atTime(18, 0)).size)
    }

    @Test
    fun nextTestSkipsFinishedLessonAndOtherEvents() {
        val lessons = listOf(Lesson(today, 3, LocalTime.of(9, 50), LocalTime.of(10, 35), "Matematyka"))
        val events = listOf(
            event("trip", today, category = "wycieczka"),
            event("later", today.plusDays(2)),
            event("today", today),
        )
        assertEquals("today", SchoolEvents.nextTest(events, lessons, today.atTime(10, 0))?.id)
        assertEquals("later", SchoolEvents.nextTest(events, lessons, today.atTime(10, 35))?.id)
        assertNull(SchoolEvents.nextTest(events.take(1), lessons, today.atTime(8, 0)))
    }

    @Test
    fun nextDaySummary() {
        val tomorrow = today.plusDays(1)
        val lessons = listOf(
            Lesson(tomorrow, 1, LocalTime.of(8, 0), LocalTime.of(8, 45), "Fizyka", status = LessonStatus.CANCELED),
            Lesson(tomorrow, 2, LocalTime.of(8, 55), LocalTime.of(9, 40), "Matematyka", status = LessonStatus.SUBSTITUTION),
            Lesson(tomorrow, 3, LocalTime.of(9, 50), LocalTime.of(10, 35), "Matematyka"),
        )
        val state = ScheduleCalculator.compute(lessons, today.atTime(16, 0))
        val summary = NextDay.of(state, lessons, listOf(event("1", tomorrow)), LuckyNumber(7, tomorrow))
        assertNotNull(summary)
        summary!!
        assertEquals(2, summary.count)
        assertEquals(LocalTime.of(8, 55), summary.first.start)
        assertEquals(1, summary.substitutions)
        assertEquals(1, summary.canceled)
        assertEquals(7, summary.luckyNumber)
        assertEquals(1, summary.events.size)
    }
}
