package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.planlekcji.librus.LibrusParser
import java.time.LocalDate

class LuckyNumberTest {
    private val thursday = LocalDate.of(2026, 12, 3)

    @Test
    fun `etykieta numerka na dziś, jutro i dalszy dzień`() {
        assertEquals("12", LuckyNumber(12, thursday).label(thursday))
        assertEquals("jutro 7", LuckyNumber(7, thursday.plusDays(1)).label(thursday))
        assertEquals("pon. 3", LuckyNumber(3, thursday.plusDays(4)).label(thursday))
    }

    @Test
    fun `miniony numerek nie jest pokazywany`() {
        assertNull(LuckyNumber(12, thursday.minusDays(1)).label(thursday))
    }

    @Test
    fun `numerek z odpowiedzi Librusa`() {
        val body = """{ "LuckyNumber": { "LuckyNumber": 12, "LuckyNumberDay": "2026-12-04" } }"""
        assertEquals(LuckyNumber(12, LocalDate.of(2026, 12, 4)), LibrusParser.parseLuckyNumber(body))
        assertNull(LibrusParser.parseLuckyNumber("""{ "LuckyNumber": { "LuckyNumber": 0, "LuckyNumberDay": "2026-12-04" } }"""))
        assertNull(LibrusParser.parseLuckyNumber("""{ "Resources": {} }"""))
    }
}
