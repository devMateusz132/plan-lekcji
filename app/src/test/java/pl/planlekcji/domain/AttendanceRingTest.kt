package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttendanceRingTest {
    private val min = 12f

    @Test
    fun `kawałki dają pełne kółko, a mały wpis jest widoczny`() {
        val sweeps = AttendanceRing.sweeps(AttendanceCounts(present = 219, late = 4, absent = 3, excused = 12, released = 2), min)
        assertEquals(360f, sweeps.values.sum(), 0.01f)
        assertEquals(5, sweeps.size)
        assertTrue(sweeps.values.all { it >= min - 0.01f })
    }

    @Test
    fun `granica obecności zgadza się z procentem`() {
        val sweeps = AttendanceRing.sweeps(AttendanceCounts(present = 159, late = 9, absent = 21, excused = 48, released = 3), min)
        val missed = sweeps.getValue(AttendanceKind.EXCUSED) + sweeps.getValue(AttendanceKind.ABSENT)
        assertEquals(360f * 69 / 240, missed, 0.01f)
    }

    @Test
    fun `same obecności i brak wpisów`() {
        assertEquals(mapOf(AttendanceKind.PRESENT to 360f), AttendanceRing.sweeps(AttendanceCounts(present = 10), min))
        assertEquals(mapOf(AttendanceKind.ABSENT to 360f), AttendanceRing.sweeps(AttendanceCounts(absent = 2), min))
        assertTrue(AttendanceRing.sweeps(AttendanceCounts(), min).isEmpty())
    }
}
