package pl.planlekcji.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime

class SyncPolicyTest {
    // 2026-11-30 to poniedziałek, 2026-12-05 sobota.
    private val mondayMorning = LocalDateTime.of(2026, 11, 30, 9, 30)
    private val mondayEvening = LocalDateTime.of(2026, 11, 30, 19, 0)
    private val night = LocalDateTime.of(2026, 11, 30, 23, 30)
    private val saturday = LocalDateTime.of(2026, 12, 5, 12, 0)

    private fun minutes(m: Long) = Duration.ofMinutes(m)

    @Test
    fun `school hours sync timetable about hourly`() {
        assertFalse(SyncPolicy.timetableDue(mondayMorning, minutes(30)))
        assertTrue(SyncPolicy.timetableDue(mondayMorning, minutes(55))) // budzik WorkManagera bywa wcześniej
        assertFalse(SyncPolicy.attendanceDue(mondayMorning, minutes(90)))
        assertTrue(SyncPolicy.attendanceDue(mondayMorning, minutes(115)))
    }

    @Test
    fun `evenings and weekends sync less often`() {
        assertFalse(SyncPolicy.timetableDue(mondayEvening, minutes(120)))
        assertTrue(SyncPolicy.timetableDue(mondayEvening, minutes(175)))
        assertFalse(SyncPolicy.timetableDue(saturday, minutes(120)))
        assertFalse(SyncPolicy.attendanceDue(saturday, minutes(300)))
        assertTrue(SyncPolicy.attendanceDue(saturday, minutes(355)))
    }

    @Test
    fun `nights never sync in background`() {
        assertFalse(SyncPolicy.timetableDue(night, Duration.ofDays(2)))
        assertFalse(SyncPolicy.timetableDue(night, null))
        assertFalse(SyncPolicy.timetableDue(LocalDateTime.of(2026, 12, 1, 5, 59), Duration.ofDays(1)))
        assertTrue(SyncPolicy.timetableDue(LocalDateTime.of(2026, 12, 1, 6, 0), Duration.ofDays(1)))
    }

    @Test
    fun `never synced is due outside the night`() {
        assertTrue(SyncPolicy.timetableDue(saturday, null))
        assertTrue(SyncPolicy.attendanceDue(mondayEvening, null))
    }
}
