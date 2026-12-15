package pl.planlekcji.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WinterSeasonTest {
    @Test
    fun `sezon obejmuje grudzień, styczeń i luty`() {
        assertTrue(WinterSeason.isActive(LocalDate.of(2026, 12, 1)))
        assertTrue(WinterSeason.isActive(LocalDate.of(2026, 12, 24)))
        assertTrue(WinterSeason.isActive(LocalDate.of(2027, 1, 15)))
        assertTrue(WinterSeason.isActive(LocalDate.of(2027, 2, 28)))
        assertTrue(WinterSeason.isActive(LocalDate.of(2028, 2, 29)))
    }

    @Test
    fun `poza sezonem śnieg nie pada`() {
        assertFalse(WinterSeason.isActive(LocalDate.of(2026, 11, 30)))
        assertFalse(WinterSeason.isActive(LocalDate.of(2027, 3, 1)))
        assertFalse(WinterSeason.isActive(LocalDate.of(2027, 7, 10)))
    }
}
