package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

class RoomPresetTest {
    private val monday = LocalDate.of(2026, 12, 7)
    private val thursday = monday.plusDays(3)

    private val preset = RoomPresets.parse(
        """
        {
          "class": "4Tc",
          "updated": "2026-12-03",
          "lessons": [
            { "day": "pon", "lesson": 1, "subject": "Zajęcia dodatkowe", "name": "Zajęcia dodatkowe", "room": null },
            { "day": "pon", "lesson": 3, "subject": "Mat.", "teacher": "Mańka", "room": "108" },
            { "day": "pon", "lesson": 5, "subject": "tworz. str. i aplik. inter.", "teacher": "Lorenc", "room": "208", "group": 1 },
            { "day": "pon", "lesson": 5, "subject": "WF", "teacher": "Stępień A", "room": "hala", "group": 2 },
            { "day": "czw", "lesson": 6, "subject": "WF", "teacher": "Michalczyszyn", "room": "teren", "group": 1 },
            { "day": "czw", "lesson": 6, "subject": "WF", "teacher": "Stępień A", "room": "hala", "group": 2 }
          ]
        }
        """,
    )

    private fun lesson(
        date: LocalDate,
        number: Int,
        subject: String,
        teacher: String? = null,
        room: String? = null,
        status: LessonStatus = LessonStatus.NORMAL,
    ) = Lesson(date, number, LocalTime.of(8, 0), LocalTime.of(8, 45), subject, room, teacher, status)

    @Test
    fun `jedyny wpis na lekcję daje salę z rozpiski`() {
        val result = RoomPresets.apply(listOf(lesson(monday, 3, "Matematyka", "Joanna Mańka", "21")), preset)
        assertEquals("108", result.single().room)
    }

    @Test
    fun `zajęcia dodatkowe zmieniają nazwę i nie mają sali`() {
        val result = RoomPresets.apply(listOf(lesson(monday, 1, "f4/2 Zmat", "Jan Telesiński", "305z")), preset).single()
        assertEquals("Zajęcia dodatkowe", result.subject)
        assertNull(result.room)
    }

    @Test
    fun `grupę rozpoznaje przedmiot i nauczyciel z Librusa`() {
        val group1 = lesson(monday, 5, "Tworzenie stron i aplikacji internetowych", "Piotr Lorenc")
        val group2 = lesson(monday, 5, "Wychowanie fizyczne", "Anna Stępień")
        assertEquals("208", RoomPresets.apply(listOf(group1), preset).single().room)
        assertEquals("hala", RoomPresets.apply(listOf(group2), preset).single().room)
    }

    @Test
    fun `ten sam przedmiot w obu grupach rozróżnia nauczyciel`() {
        val result = RoomPresets.apply(listOf(lesson(thursday, 6, "Wychowanie fizyczne", "Marek Michalczyszyn")), preset)
        assertEquals("teren", result.single().room)
    }

    @Test
    fun `niejednoznaczne dopasowanie zostawia salę z Librusa`() {
        val result = RoomPresets.apply(listOf(lesson(monday, 5, "Religia", "Ktoś Inny", "12")), preset)
        assertEquals("12", result.single().room)
    }

    @Test
    fun `zastępstwo zostawia przedmiot i salę z Librusa`() {
        val substitution = lesson(monday, 3, "Fizyka", "Ewa Szałańska", "106", LessonStatus.SUBSTITUTION)
        assertEquals(substitution, RoomPresets.apply(listOf(substitution), preset).single())
        val withoutRoom = substitution.copy(room = null)
        assertEquals("108", RoomPresets.apply(listOf(withoutRoom), preset).single().room)
    }

    @Test
    fun `grupa ucznia z lekcji grupowych`() {
        val lessons = listOf(
            lesson(monday, 5, "Tworzenie stron i aplikacji internetowych", "Piotr Lorenc"),
            lesson(thursday, 6, "Wychowanie fizyczne", "Marek Michalczyszyn"),
            lesson(monday, 3, "Matematyka", "Joanna Mańka"),
        )
        assertEquals(1, RoomPresets.detectGroup(lessons, preset))
        assertNull(RoomPresets.detectGroup(emptyList(), preset))
    }

    @Test
    fun `dopasowanie nauczycieli i skrótów przedmiotów`() {
        assertTrue(RoomPresets.teacherMatches("Stępień A", "Anna Stępień"))
        assertFalse(RoomPresets.teacherMatches("Stępień I", "Anna Stępień"))
        assertTrue(RoomPresets.teacherMatches("Łanik", "Tomasz Łanik"))
        assertTrue(RoomPresets.subjectMatches("Jęz. ang.", "Język angielski"))
        assertTrue(RoomPresets.subjectMatches("Wit. i apl. inter.", "Witryny i aplikacje internetowe"))
        assertTrue(RoomPresets.subjectMatches("WF", "Wychowanie fizyczne"))
        assertFalse(RoomPresets.subjectMatches("Jęz. niem.", "Język angielski"))
    }

    @Test
    fun `błędy w pliku są opisane`() {
        expectError("""{ "class": "4Tc", "updated": "x", "lessons": [ { "day": "pn", "lesson": 1, "subject": "A", "room": "1" } ] }""", "nieznany dzień")
        expectError("""{ "class": "4Tc", "updated": "x", "lessons": [ { "day": "pon", "lesson": 1, "subject": "A" } ] }""", "brak pola \"room\"")
        expectError("""{ "class": "4Tc", "updated": "x", "lessons": [ { "day": "pon", "subject": "A", "room": "1" } ] }""", "\"lesson\"")
        expectError("""{ "class": "4Tc", "lessons": [] """, "JSON")
    }

    @Test
    fun `rozpiska na rok ma pierwszeństwo i zmienia się w przerwie świątecznej`() {
        assertEquals(listOf("4Tc/2026", "4Tc"), RoomPresets.paths("4 Tc", LocalDate.of(2026, 12, 21)))
        assertEquals(listOf("4Tc/2027", "4Tc"), RoomPresets.paths("4Tc", LocalDate.of(2026, 12, 28)))
        assertEquals(listOf("4Tc/2027", "4Tc"), RoomPresets.paths("4Tc", LocalDate.of(2027, 1, 4)))
    }

    /** Każdy plik w presets/ musi się wczytać i mieć nazwę zgodną z klasą - pilnuje tego CI przy każdej zmianie. */
    @Test
    fun `rozpiski z repozytorium są poprawne`() {
        val dir = listOf(File("../presets"), File("presets")).firstOrNull { it.isDirectory }
            ?: return fail("Brak katalogu presets/")
        val files = dir.walkTopDown().filter { it.extension == "json" }.toList()
        assertTrue("Brak plików w presets/", files.isNotEmpty())
        for (file in files) {
            // presets/4Tc.json albo presets/4Tc/2027.json
            val yearly = file.parentFile != dir
            if (yearly) assertTrue("${file.path}: nazwa pliku musi być rokiem", file.nameWithoutExtension.matches(Regex("20\\d\\d")))
            val expectedClass = if (yearly) file.parentFile.name else file.nameWithoutExtension
            val parsed = try {
                RoomPresets.parse(file.readText())
            } catch (e: PresetFormatException) {
                fail("${file.path}: ${e.message}")
                return
            }
            assertEquals("${file.path}: pole \"class\" musi pasować do nazwy pliku albo folderu", expectedClass, parsed.className)
            LocalDate.parse(parsed.updated) // „updated” w formacie RRRR-MM-DD
            val duplicates = parsed.lessons.groupBy { Triple(it.day, it.number, it.group) }.filterValues { it.size > 1 }.keys
            assertTrue("${file.path}: powtórzone lekcje $duplicates", duplicates.isEmpty())
        }
    }

    private fun expectError(text: String, fragment: String) {
        try {
            RoomPresets.parse(text)
            fail("Oczekiwano błędu: $fragment")
        } catch (e: PresetFormatException) {
            assertTrue("${e.message} nie zawiera „$fragment”", e.message.orEmpty().contains(fragment))
        }
    }
}
