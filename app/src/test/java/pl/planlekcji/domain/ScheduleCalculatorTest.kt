package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ScheduleCalculatorTest {

    // 2026-11-30 to poniedziałek, 2026-12-04 piątek.
    private val monday = LocalDate.of(2026, 11, 30)
    private val tuesday = monday.plusDays(1)
    private val friday = monday.plusDays(4)
    private val nextMonday = monday.plusDays(7)

    private fun lesson(
        date: LocalDate,
        number: Int,
        start: String,
        end: String,
        subject: String,
        status: LessonStatus = LessonStatus.NORMAL,
    ) = Lesson(date, number, LocalTime.parse(start), LocalTime.parse(end), subject, status = status)

    private val math = lesson(monday, 1, "08:00", "08:45", "Matematyka")
    private val polish = lesson(monday, 2, "08:55", "09:40", "Polski")
    private val physics = lesson(monday, 3, "09:50", "10:35", "Fizyka")
    private val tuesdayFirst = lesson(tuesday, 2, "08:55", "09:40", "Historia")
    private val fridayLast = lesson(friday, 1, "08:00", "08:45", "WF")
    private val nextMondayFirst = lesson(nextMonday, 1, "08:00", "08:45", "Matematyka")

    private val week = listOf(physics, tuesdayFirst, math, polish, fridayLast, nextMondayFirst) // celowo nieposortowane

    private fun at(date: LocalDate, time: String): LocalDateTime = date.atTime(LocalTime.parse(time))

    @Test
    fun `before first lesson is BeforeSchool`() {
        val state = ScheduleCalculator.compute(week, at(monday, "07:30"))
        assertEquals(ScheduleState.BeforeSchool(math), state)
        assertEquals(math.startAt, state.changesAt)
    }

    @Test
    fun `exactly at start the lesson is already running`() {
        val state = ScheduleCalculator.compute(week, at(monday, "08:00"))
        assertEquals(ScheduleState.InLesson(math, polish), state)
    }

    @Test
    fun `during lesson shows current and next with progress`() {
        val now = at(monday, "08:30")
        val state = ScheduleCalculator.compute(week, now) as ScheduleState.InLesson
        assertEquals(math, state.lesson)
        assertEquals(polish, state.next)
        assertEquals(math.endAt, state.changesAt)
        assertEquals(30f / 45f, state.progress(now), 0.001f)
    }

    @Test
    fun `exactly at end it is a break`() {
        val state = ScheduleCalculator.compute(week, at(monday, "08:45"))
        assertEquals(ScheduleState.Break(math, polish), state)
        assertEquals(polish.startAt, state.changesAt)
    }

    @Test
    fun `last lesson of the day has no next`() {
        val state = ScheduleCalculator.compute(week, at(monday, "10:00")) as ScheduleState.InLesson
        assertEquals(physics, state.lesson)
        assertNull(state.next)
    }

    @Test
    fun `after school points to tomorrow and changes at midnight`() {
        val now = at(monday, "15:00")
        val state = ScheduleCalculator.compute(week, now)
        assertEquals(ScheduleState.NoMoreToday(tuesdayFirst, now), state)
        assertEquals(tuesday.atStartOfDay(), state.changesAt)
    }

    @Test
    fun `friday afternoon points to next monday`() {
        val state = ScheduleCalculator.compute(week, at(friday, "12:00")) as ScheduleState.NoMoreToday
        assertEquals(nextMondayFirst, state.next)
    }

    @Test
    fun `day without lessons before first lesson changes at midnight`() {
        // Środa: brak lekcji, następna w piątek.
        val wednesday = monday.plusDays(2)
        val now = at(wednesday, "07:00")
        val state = ScheduleCalculator.compute(week, now) as ScheduleState.NoMoreToday
        assertEquals(fridayLast, state.next)
        assertEquals(wednesday.plusDays(1).atStartOfDay(), state.changesAt)
    }

    @Test
    fun `canceled lesson is skipped`() {
        val canceledPolish = polish.copy(status = LessonStatus.CANCELED)
        val lessons = listOf(math, canceledPolish, physics)

        val duringCanceled = ScheduleCalculator.compute(lessons, at(monday, "09:00"))
        assertEquals(ScheduleState.Break(math, physics), duringCanceled)

        val duringMath = ScheduleCalculator.compute(lessons, at(monday, "08:10")) as ScheduleState.InLesson
        assertEquals(physics, duringMath.next)
    }

    @Test
    fun `canceled first lesson means school starts later`() {
        val lessons = listOf(math.copy(status = LessonStatus.CANCELED), polish)
        val state = ScheduleCalculator.compute(lessons, at(monday, "08:10"))
        assertEquals(ScheduleState.BeforeSchool(polish), state)
    }

    @Test
    fun `substitution counts as a normal lesson`() {
        val sub = polish.copy(status = LessonStatus.SUBSTITUTION, subject = "Biologia")
        val state = ScheduleCalculator.compute(listOf(math, sub), at(monday, "09:00")) as ScheduleState.InLesson
        assertEquals(sub, state.lesson)
    }

    @Test
    fun `no future lessons means NothingPlanned`() {
        assertSame(ScheduleState.NothingPlanned, ScheduleCalculator.compute(emptyList(), at(monday, "08:00")))
        val state = ScheduleCalculator.compute(listOf(math), at(monday, "12:00"))
        assertSame(ScheduleState.NothingPlanned, state)
        assertNull(state.changesAt)
    }

    @Test
    fun `progress is clamped`() {
        val state = ScheduleState.InLesson(math, null)
        assertEquals(0f, state.progress(at(monday, "07:00")), 0f)
        assertEquals(1f, state.progress(at(monday, "09:00")), 0f)
        assertTrue(state.progress(at(monday, "08:22")) in 0.48f..0.5f)
    }
}
