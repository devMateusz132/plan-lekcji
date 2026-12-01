package pl.planlekcji.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectPaletteTest {

    @Test
    fun `same subject always gets the same colour`() {
        assertEquals(SubjectPalette.indexFor("Matematyka"), SubjectPalette.indexFor("  matematyka "))
        assertEquals(SubjectPalette.indexFor("Język polski"), SubjectPalette.indexFor("Język polski"))
    }

    @Test
    fun `indexes stay within the palette and use several colours`() {
        val subjects = listOf(
            "Matematyka", "Język polski", "Język angielski", "Język niemiecki", "Historia", "Fizyka",
            "Chemia", "Biologia", "Geografia", "Informatyka", "Wychowanie fizyczne", "Religia",
        )
        val indexes = subjects.map(SubjectPalette::indexFor)
        assertTrue(indexes.all { it in 0 until SubjectPalette.size })
        assertTrue("za mało różnych kolorów: $indexes", indexes.toSet().size >= 5)
    }
}
