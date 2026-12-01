package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DayProgressTest {

    private val day = LocalDate.of(2026, 12, 2)

    private fun lesson(n: Int, start: String, end: String, subject: String, status: LessonStatus = LessonStatus.NORMAL) =
        Lesson(day, n, LocalTime.parse(start), LocalTime.parse(end), subject, status = status)

    private val lessons = listOf(
        lesson(2, "08:55", "09:40", "Polski"),
        lesson(1, "08:00", "08:45", "Niemiecki"),
        lesson(3, "09:50", "10:35", "Matematyka", LessonStatus.CANCELED),
        lesson(4, "10:45", "11:30", "Historia"),
    )

    @Test
    fun `segments alternate lessons and breaks, cancelled lessons become gaps`() {
        val progress = DayProgress.of(lessons, day.atTime(9, 0))!!
        assertEquals(listOf(45, 10, 45, 65, 45), progress.segments.map { it.minutes })
        assertEquals(listOf("Niemiecki", null, "Polski", null, "Historia"), progress.segments.map { it.lesson?.subject })
        assertEquals(210, progress.totalMinutes)
        assertEquals(60, progress.elapsedMinutes)
        assertEquals(day.atTime(11, 30), progress.end)
    }

    @Test
    fun `elapsed is clamped before and after school`() {
        assertEquals(0, DayProgress.of(lessons, day.atTime(7, 30))!!.elapsedMinutes)
        assertEquals(210, DayProgress.of(lessons, day.atTime(15, 0))!!.elapsedMinutes)
    }

    @Test
    fun `overlapping entries are counted once`() {
        val overlapping = lessons + lesson(2, "08:55", "09:40", "Biologia", LessonStatus.SUBSTITUTION)
        assertEquals(210, DayProgress.of(overlapping, day.atTime(9, 0))!!.totalMinutes)
    }

    @Test
    fun `no lessons today`() {
        assertNull(DayProgress.of(lessons, day.plusDays(1).atTime(9, 0)))
        assertNull(DayProgress.of(listOf(lesson(1, "08:00", "08:45", "WF", LessonStatus.CANCELED)), day.atTime(8, 0)))
    }
}
