package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HolidayBreakTest {
    @Test
    fun `życzenia świąteczne, potem noworoczne, a 4 stycznia wraca plan`() {
        assertNull(HolidayBreak.greeting(LocalDate.of(2026, 12, 20)))
        assertEquals(HolidayGreeting.CHRISTMAS, HolidayBreak.greeting(LocalDate.of(2026, 12, 21)))
        assertEquals(HolidayGreeting.CHRISTMAS, HolidayBreak.greeting(LocalDate.of(2026, 12, 26)))
        assertEquals(HolidayGreeting.NEW_YEAR, HolidayBreak.greeting(LocalDate.of(2026, 12, 27)))
        assertEquals(HolidayGreeting.NEW_YEAR, HolidayBreak.greeting(LocalDate.of(2027, 1, 3)))
        assertNull(HolidayBreak.greeting(LocalDate.of(2027, 1, 4)))
        assertFalse(HolidayBreak.isActive(LocalDate.of(2027, 12, 24)))
    }

    @Test
    fun `dni do powrotu do szkoły`() {
        assertEquals(14, HolidayBreak.daysLeft(LocalDate.of(2026, 12, 21)))
        assertEquals(1, HolidayBreak.daysLeft(LocalDate.of(2027, 1, 3)))
    }
}
