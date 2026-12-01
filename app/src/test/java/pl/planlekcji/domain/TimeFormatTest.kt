package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

class TimeFormatTest {

    @Test
    fun `countdown shows minutes and seconds under an hour`() {
        assertEquals("12:05", TimeFormat.countdown(Duration.ofSeconds(12 * 60 + 5)))
        assertEquals("0:09", TimeFormat.countdown(Duration.ofSeconds(9)))
        assertEquals("0:00", TimeFormat.countdown(Duration.ofSeconds(-3)))
    }

    @Test
    fun `countdown shows hours for long waits`() {
        assertEquals("1 h 05 min", TimeFormat.countdown(Duration.ofMinutes(65)))
        assertEquals("15 h 30 min", TimeFormat.countdown(Duration.ofMinutes(15 * 60 + 30)))
    }

    @Test
    fun `minutes round up`() {
        assertEquals("1 min", TimeFormat.minutes(Duration.ofSeconds(1)))
        assertEquals("12 min", TimeFormat.minutes(Duration.ofSeconds(11 * 60 + 30)))
        assertEquals("1 h", TimeFormat.minutes(Duration.ofMinutes(60)))
        assertEquals("1 h 5 min", TimeFormat.minutes(Duration.ofMinutes(65)))
        assertEquals("0 min", TimeFormat.minutes(Duration.ZERO))
    }

    @Test
    fun `polish names`() {
        assertEquals("08:05", TimeFormat.time(LocalTime.of(8, 5)))
        assertEquals("Poniedziałek", TimeFormat.dayName(DayOfWeek.MONDAY))
        assertEquals("1 grudnia", TimeFormat.dayAndMonth(LocalDate.of(2026, 12, 1)))
    }
}
