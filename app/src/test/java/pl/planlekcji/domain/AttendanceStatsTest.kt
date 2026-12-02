package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AttendanceStatsTest {

    private var nextId = 0
    private fun entry(day: Int, lesson: Int, subject: String, kind: AttendanceKind, semester: Int = 1) =
        AttendanceEntry((nextId++).toString(), LocalDate.of(2026, 11, day), lesson, subject, kind, "x", "", semester)

    @Test
    fun `percent counts only absences against attendance`() {
        val counts = AttendanceCounts(present = 6, late = 1, absent = 1, excused = 1, released = 1)
        assertEquals(10, counts.total)
        assertEquals(2, counts.absences)
        assertEquals(80.0, counts.percent!!, 1e-9)
        assertNull(AttendanceCounts().percent)
    }

    @Test
    fun `subjects sorted from lowest attendance and days newest first`() {
        val entries = listOf(
            entry(2, 1, "Matematyka", AttendanceKind.PRESENT),
            entry(2, 2, "Fizyka", AttendanceKind.ABSENT),
            entry(3, 1, "Matematyka", AttendanceKind.LATE),
            entry(3, 2, "Fizyka", AttendanceKind.PRESENT),
            entry(4, 3, "Fizyka", AttendanceKind.EXCUSED),
            entry(4, 1, "Historia", AttendanceKind.PRESENT),
        )
        val summary = AttendanceStats.summarize(entries, AttendancePeriod.YEAR)

        assertEquals(listOf("Fizyka", "Historia", "Matematyka"), summary.subjects.map { it.subject })
        val physics = summary.subjects.first()
        assertEquals(3, physics.counts.total)
        assertEquals(2, physics.counts.absences)
        assertEquals(listOf(4, 2), physics.notable.map { it.date.dayOfMonth }) // od najnowszych, bez obecności

        assertEquals(listOf(4, 3, 2), summary.days.map { it.date.dayOfMonth })
        assertEquals(6, summary.total.total)
        assertEquals(2, summary.total.absences)
    }

    @Test
    fun `period filters semesters`() {
        val entries = listOf(
            entry(2, 1, "Matematyka", AttendanceKind.ABSENT, semester = 1),
            entry(3, 1, "Matematyka", AttendanceKind.PRESENT, semester = 2),
        )
        assertEquals(1, AttendanceStats.summarize(entries, AttendancePeriod.SEMESTER_1).total.absent)
        assertEquals(0, AttendanceStats.summarize(entries, AttendancePeriod.SEMESTER_2).total.absent)
        assertEquals(2, AttendanceStats.summarize(entries, AttendancePeriod.YEAR).total.total)
        assertEquals(AttendancePeriod.SEMESTER_2, AttendanceStats.defaultPeriod(entries))
        assertEquals(AttendancePeriod.SEMESTER_1, AttendanceStats.defaultPeriod(entries.take(1)))
    }

    @Test
    fun `percent text never rounds up to 100`() {
        assertEquals("100%", TimeFormat.percent(100.0))
        assertEquals("99,9%", TimeFormat.percent(99.96))
        assertEquals("94,3%", TimeFormat.percent(94.35))
        assertEquals("50%", TimeFormat.percent(50.0))
        assertEquals("0%", TimeFormat.percent(0.0))
    }

    @Test
    fun `polish plural forms`() {
        fun form(n: Int) = TimeFormat.polishPlural(n, "one", "few", "many")
        assertEquals("one", form(1))
        assertEquals("few", form(2))
        assertEquals("few", form(4))
        assertEquals("many", form(5))
        assertEquals("many", form(12))
        assertEquals("many", form(14))
        assertEquals("few", form(22))
        assertEquals("many", form(25))
        assertEquals("many", form(0))
    }
}
