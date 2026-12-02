package pl.planlekcji.librus

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.planlekcji.domain.AttendanceKind
import java.time.LocalDate

/** Przykładowe odpowiedzi mają strukturę jak w API Librusa; dane są zmyślone. */
class AttendanceParserTest {

    private val types = """
        {"Types":[
          {"Id":1,"Name":"Nieobecność","Short":"nb","Standard":true,"IsPresenceKind":false},
          {"Id":2,"Name":"Spóźnienie","Short":"sp","Standard":true},
          {"Id":3,"Name":"Nieobecność uspr.","Short":"u","Standard":true},
          {"Id":4,"Name":"Zwolnienie","Short":"zw","Standard":true},
          {"Id":100,"Name":"Obecność","Short":"ob","Standard":true},
          {"Id":1234,"Name":"Wycieczka","Short":"wy","Standard":false,"StandardType":{"Id":100,"Url":"x"}},
          {"Id":1235,"Name":"Zwolniony / obecny","Short":"","Standard":false,"StandardType":{"Id":4}}
        ]}
    """.trimIndent()

    private val lessons = """{"Lessons":[{"Id":7,"Subject":{"Id":1},"Teacher":{"Id":10}},{"Id":8,"Subject":{"Id":2}},{"Id":9}]}"""
    private val subjects = mapOf("1" to "Matematyka", "2" to "Fizyka")

    private val attendances = """
        {"Attendances":[
          {"Id":"501","Lesson":{"Id":7},"Date":"2026-11-30","LessonNo":1,"Semester":1,"Type":{"Id":1}},
          {"Id":502,"Lesson":{"Id":8},"Date":"2026-11-30","LessonNo":"2","Semester":"1","Type":{"Id":3}},
          {"Id":"t503","Date":"2026-12-01","LessonNo":3,"Semester":1,"Type":{"Id":1234}},
          {"Id":504,"Lesson":{"Id":7},"Date":"2026-12-01","LessonNo":4,"Semester":1,"Type":{"Id":1235}},
          {"Id":505,"Lesson":{"Id":7},"Date":"2026-12-02","LessonNo":1,"Semester":2,"Type":{"Id":2}},
          {"Id":506,"Lesson":{"Id":99},"Date":"2026-12-02","LessonNo":2,"Semester":2,"Type":{"Id":4}},
          {"Id":507,"Lesson":{"Id":7},"Date":"zła","LessonNo":1,"Type":{"Id":1}},
          {"Id":508,"Lesson":{"Id":7},"Date":"2026-12-02","LessonNo":3}
        ]}
    """.trimIndent()

    @Test
    fun `types map to standard kinds`() {
        val parsed = LibrusParser.parseAttendanceTypes(types)
        assertEquals(AttendanceKind.ABSENT, parsed["1"]?.kind)
        assertEquals(AttendanceKind.LATE, parsed["2"]?.kind)
        assertEquals(AttendanceKind.EXCUSED, parsed["3"]?.kind)
        assertEquals(AttendanceKind.RELEASED, parsed["4"]?.kind)
        assertEquals(AttendanceKind.PRESENT, parsed["100"]?.kind)
        assertEquals(AttendanceKind.PRESENT, parsed["1234"]?.kind) // własny typ szkoły → typ standardowy
        assertEquals(AttendanceKind.RELEASED, parsed["1235"]?.kind)
        assertEquals("zwo", parsed["1235"]?.short) // pusty skrót → z nazwy
    }

    @Test
    fun `attendances get subject through lesson and skip broken entries`() {
        val entries = LibrusParser.parseAttendances(
            attendances,
            LibrusParser.parseAttendanceTypes(types),
            LibrusParser.parseLessonSubjects(lessons),
            subjects,
        )
        assertEquals(listOf("501", "502", "t503", "504", "505", "506"), entries.map { it.id })

        val first = entries[0]
        assertEquals(LocalDate.of(2026, 11, 30), first.date)
        assertEquals("Matematyka", first.subject)
        assertEquals(AttendanceKind.ABSENT, first.kind)
        assertEquals("nb", first.short)
        assertEquals(1, first.semester)

        assertEquals("Fizyka", entries[1].subject)
        assertEquals(2, entries[1].lessonNo) // numer jako tekst
        assertEquals(LibrusParser.OTHER_SUBJECT, entries[2].subject) // bez lekcji
        assertEquals(LibrusParser.OTHER_SUBJECT, entries[5].subject) // nieznana lekcja
        assertEquals(2, entries[4].semester)
        assertEquals(AttendanceKind.LATE, entries[4].kind)
    }

    @Test
    fun `unknown type falls back to standard id`() {
        val entries = LibrusParser.parseAttendances(attendances, emptyMap(), emptyMap(), emptyMap())
        assertEquals(AttendanceKind.ABSENT, entries.first { it.id == "501" }.kind)
        assertEquals(AttendanceKind.PRESENT, entries.first { it.id == "t503" }.kind)
    }

    @Test
    fun `missing arrays give empty results`() {
        assertEquals(emptyMap<String, AttendanceType>(), LibrusParser.parseAttendanceTypes("{}"))
        assertEquals(emptyMap<String, String>(), LibrusParser.parseLessonSubjects("{}"))
        assertEquals(0, LibrusParser.parseAttendances("{}", emptyMap(), emptyMap(), emptyMap()).size)
    }
}
