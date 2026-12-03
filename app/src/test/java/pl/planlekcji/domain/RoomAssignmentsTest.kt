package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class RoomAssignmentsTest {
    private val day = LocalDate.of(2026, 12, 7)

    private fun lesson(subject: String, room: String? = null, status: LessonStatus = LessonStatus.NORMAL) =
        Lesson(day, 1, LocalTime.of(8, 0), LocalTime.of(8, 45), subject, room = room, status = status)

    @Test
    fun `przypisana sala zastępuje salę z Librusa i uzupełnia brakującą`() {
        val result = RoomAssignments.apply(
            listOf(lesson("Fizyka", room = "21"), lesson("Matematyka"), lesson("Chemia", room = "6")),
            mapOf("Fizyka" to "F1-110", "Matematyka" to "107"),
        )
        assertEquals(listOf("F1-110", "107", "6"), result.map { it.room })
    }

    @Test
    fun `nazwa przedmiotu bez wielkości liter i spacji na brzegach`() {
        val result = RoomAssignments.apply(listOf(lesson(" język polski ")), mapOf("Język polski" to "205"))
        assertEquals("205", result.single().room)
    }

    @Test
    fun `w zastępstwie wygrywa sala z Librusa, a bez niej przypisana`() {
        val assignments = mapOf("Biologia" to "305")
        val withRoom = RoomAssignments.apply(listOf(lesson("Biologia", "12", LessonStatus.SUBSTITUTION)), assignments)
        val withoutRoom = RoomAssignments.apply(listOf(lesson("Biologia", null, LessonStatus.SUBSTITUTION)), assignments)
        assertEquals("12", withRoom.single().room)
        assertEquals("305", withoutRoom.single().room)
    }

    @Test
    fun `bez przypisań lista zostaje ta sama`() {
        val lessons = listOf(lesson("Fizyka", "21"))
        assertSame(lessons, RoomAssignments.apply(lessons, emptyMap()))
    }

    @Test
    fun `pusta sala to brak przypisania`() {
        assertNull(RoomAssignments.normalizeRoom("   "))
        assertEquals("F1-110", RoomAssignments.normalizeRoom(" F1-110 "))
    }

    @Test
    fun `sale sortowane liczbami, potem pozostałe`() {
        val sorted = listOf("F1-110", "305", "6", "107", "205").sortedWith(RoomAssignments.roomOrder)
        assertEquals(listOf("6", "107", "205", "305", "F1-110"), sorted)
    }
}
