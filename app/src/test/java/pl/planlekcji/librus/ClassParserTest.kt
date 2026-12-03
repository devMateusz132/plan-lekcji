package pl.planlekcji.librus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClassParserTest {
    @Test
    fun `klasa z numeru i symbolu`() {
        assertEquals("4Tc", LibrusParser.parseClass("""{ "Class": { "Id": 7, "Number": 4, "Symbol": "Tc" } }"""))
        assertEquals("4Tc", LibrusParser.parseClass("""{ "Classes": [ { "Number": "4", "Symbol": "Tc" } ] }"""))
    }

    @Test
    fun `brak klasy`() {
        assertNull(LibrusParser.parseClass("""{ "Class": { "Id": 7 } }"""))
        assertNull(LibrusParser.parseClass("""{ "Resources": {} }"""))
    }
}
