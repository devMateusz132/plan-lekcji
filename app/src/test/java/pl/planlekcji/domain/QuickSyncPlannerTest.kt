package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class QuickSyncPlannerTest {
    private val monday = LocalDate.of(2026, 12, 7)

    private fun lesson(date: LocalDate, number: Int, start: String, end: String) =
        Lesson(date, number, LocalTime.parse(start), LocalTime.parse(end), "Lekcja $number")

    private val day = listOf(
        lesson(monday, 1, "08:00", "08:45"),
        lesson(monday, 2, "08:55", "09:40"),
    )

    @Test
    fun morningEveryTenMinutesThenAfterBells() {
        val slots = QuickSyncPlanner.slots(monday, day).map { it.toLocalTime().toString() }
        assertEquals(listOf("06:30", "06:40", "06:50", "07:00", "07:10", "07:20", "07:30", "07:40", "07:50", "08:47", "09:42"), slots)
    }

    @Test
    fun lateFirstLessonStartsWindowNinetyMinutesBefore() {
        val late = listOf(lesson(monday, 4, "10:40", "11:25"))
        val slots = QuickSyncPlanner.slots(monday, late).map { it.toLocalTime().toString() }
        assertEquals("09:10", slots.first())
        assertEquals("11:27", slots.last())
    }

    @Test
    fun nextAfterNow() {
        assertEquals(monday.atTime(8, 47), QuickSyncPlanner.next(day, monday.atTime(8, 0)))
        assertEquals(monday.atTime(6, 30), QuickSyncPlanner.next(day, monday.atTime(5, 0)))
    }

    @Test
    fun jumpsToNextSchoolDay() {
        val tuesday = monday.plusDays(1)
        val lessons = day + lesson(tuesday, 1, "07:10", "07:55")
        assertEquals(tuesday.atTime(6, 30), QuickSyncPlanner.next(lessons, monday.atTime(10, 0)))
    }

    @Test
    fun nothingWithoutLessons() {
        assertNull(QuickSyncPlanner.next(emptyList(), LocalDateTime.of(2026, 12, 7, 8, 0)))
    }
}
