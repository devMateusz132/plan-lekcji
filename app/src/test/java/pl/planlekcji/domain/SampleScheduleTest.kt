package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class SampleScheduleTest {

    private val monday = LocalDate.of(2026, 11, 30)

    @Test
    fun `sample covers only school days and lessons do not overlap`() {
        val lessons = SampleSchedule.forWeeks(monday, weeks = 2)
        assertTrue(lessons.isNotEmpty())
        assertTrue(lessons.none { it.date.dayOfWeek == DayOfWeek.SATURDAY || it.date.dayOfWeek == DayOfWeek.SUNDAY })
        assertEquals(10, lessons.map { it.date }.distinct().size)

        lessons.groupBy { it.date }.values.forEach { day ->
            day.sortedBy { it.start }.zipWithNext().forEach { (a, b) -> assertTrue(a.end <= b.start) }
        }
    }

    @Test
    fun `sample contains a canceled lesson and a substitution`() {
        val lessons = SampleSchedule.forWeeks(monday, weeks = 1)
        assertTrue(lessons.any { it.status == LessonStatus.CANCELED })
        assertTrue(lessons.any { it.status == LessonStatus.SUBSTITUTION })
    }
}
