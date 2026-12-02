package pl.planlekcji.librus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.planlekcji.domain.LessonStatus
import java.time.LocalDate
import java.time.LocalTime

/** Przykładowe odpowiedzi mają strukturę jak w API Librusa; dane są zmyślone. */
class LibrusParserTest {

    private val subjects = """{"Subjects":[{"Id":1,"Name":"Matematyka","Short":"mat"},{"Id":2,"Name":"Fizyka","Short":"fiz"},{"Id":3,"Name":"Historia"}]}"""
    private val users = """{"Users":[{"Id":10,"FirstName":"Anna","LastName":"Nowak"},{"Id":11,"FirstName":"Piotr","LastName":"Zając"}]}"""
    private val classrooms = """{"Classrooms":[{"Id":100,"Name":"Pracownia matematyczna","Symbol":"21"},{"Id":101,"Name":"104","Symbol":""}]}"""

    private val timetable = """
        {"Timetable":{
          "2026-11-30":[
            [{"Lesson":{"Id":5},"Subject":{"Id":1,"Url":"x"},"Teacher":{"Id":10},"Classroom":{"Id":100},
              "LessonNo":"1","HourFrom":"8:00","HourTo":"08:45","IsCanceled":false,"IsSubstitutionClass":false}],
            [{"Subject":{"Id":2},"Teacher":{"Id":11},"Classroom":{"Id":101},
              "LessonNo":2,"HourFrom":"08:55","HourTo":"09:40","IsCanceled":true,"IsSubstitutionClass":false}],
            [],
            [{"Subject":{"Id":3},"Teacher":{"Id":10},"LessonNo":4,"HourFrom":"10:45","HourTo":"11:30",
              "IsCanceled":false,"IsSubstitutionClass":true,"OrgSubject":{"Id":1},"OrgTeacher":{"Id":11}}],
            [{"Subject":{"Id":1},"LessonNo":5,"HourFrom":"bad","HourTo":"12:35"}]
          ],
          "2026-12-01":[],
          "zła-data":[[{"LessonNo":1,"HourFrom":"8:00","HourTo":"8:45"}]]
        }}
    """.trimIndent()

    private fun dictionaries() = Dictionaries(
        subjects = LibrusParser.parseSubjects(subjects),
        teachers = LibrusParser.parseUsers(users),
        classrooms = LibrusParser.parseClassrooms(classrooms),
    )

    @Test
    fun `dictionaries map ids to names`() {
        val d = dictionaries()
        assertEquals("Matematyka", d.subjects["1"])
        assertEquals("Anna Nowak", d.teachers["10"])
        assertEquals("21", d.classrooms["100"])
        assertEquals("104", d.classrooms["101"]) // pusty symbol → nazwa
    }

    @Test
    fun `timetable is parsed with names, statuses and times`() {
        val lessons = LibrusParser.parseTimetable(timetable, dictionaries())
        assertEquals(3, lessons.size) // lekcja z błędną godziną i dzień z błędną datą pominięte

        val math = lessons[0]
        assertEquals(LocalDate.of(2026, 11, 30), math.date)
        assertEquals(1, math.number)
        assertEquals(LocalTime.of(8, 0), math.start)
        assertEquals(LocalTime.of(8, 45), math.end)
        assertEquals("Matematyka", math.subject)
        assertEquals("21", math.room)
        assertEquals("Anna Nowak", math.teacher)
        assertEquals(LessonStatus.NORMAL, math.status)

        assertEquals(LessonStatus.CANCELED, lessons[1].status)
        assertEquals("Fizyka", lessons[1].subject)

        val substitution = lessons[2]
        assertEquals(LessonStatus.SUBSTITUTION, substitution.status)
        assertEquals("Historia", substitution.subject)
        assertNull(substitution.room)
    }

    @Test
    fun `names fall back to inline fields when dictionaries are missing`() {
        val body = """{"Timetable":{"2026-11-30":[[{"Subject":{"Id":9,"Name":"Chemia"},"Teacher":{"Id":7,"FirstName":"Jan","LastName":"Kos"},
            "LessonNo":1,"HourFrom":"8:00","HourTo":"8:45"}]]}}"""
        val lesson = LibrusParser.parseTimetable(body, Dictionaries()).single()
        assertEquals("Chemia", lesson.subject)
        assertEquals("Jan Kos", lesson.teacher)
    }

    @Test
    fun `tokens and token errors`() {
        val tokens = LibrusParser.parseTokens("""{"token_type":"Bearer","expires_in":3600,"access_token":"A","refresh_token":"R"}""", 1_000)
        assertEquals("A", tokens.accessToken)
        assertEquals("R", tokens.refreshToken)
        assertEquals(1_000 + 3_600_000L, tokens.expiresAtMillis)

        assertEquals(LibrusErrorKind.SESSION_EXPIRED, LibrusParser.parseTokenError("""{"error":"invalid_request","hint":"Token has been revoked"}"""))
        assertEquals(LibrusErrorKind.UNEXPECTED, LibrusParser.parseTokenError("not json"))
    }

    @Test
    fun `synergia accounts`() {
        val list = LibrusParser.parseAccounts(
            """{"lastModification":1,"accounts":[{"id":1,"login":"123u","accessToken":"T","studentName":"Jan Kowalski"},{"id":2,"login":""}]}""",
        )
        assertEquals(listOf(SynergiaAccount("123u", "T", "Jan Kowalski")), list)
        assertEquals("T2", LibrusParser.parseAccount("""{"id":1,"login":"123u","accessToken":"T2"}""").accessToken)
    }

    @Test
    fun `api and portal errors`() {
        assertEquals(LibrusErrorKind.SESSION_EXPIRED, LibrusParser.parseApiError(401, """{"Status":"Error","Code":"TokenIsExpired"}""").kind)
        assertEquals(LibrusErrorKind.MAINTENANCE, LibrusParser.parseApiError(503, "").kind)
        assertEquals(
            LibrusErrorKind.TIMETABLE_NOT_PUBLIC,
            LibrusParser.parseApiError(403, """{"Code":"AccessDeny","Message":"Student timetable is not public"}""").kind,
        )
        assertEquals(LibrusErrorKind.ACCOUNT_DISCONNECTED, LibrusParser.parsePortalError(400, """{"reason":"requires_an_action"}""").kind)
        assertEquals(LibrusErrorKind.SESSION_EXPIRED, LibrusParser.parsePortalError(401, "").kind)
    }

    @Test
    fun `synergia login form responses`() {
        assertEquals(
            SynergiaLoginResult.Continue("/OAuth/Authorization/2FA?client_id=46"),
            LibrusParser.parseSynergiaLogin("""{"status":"ok","goTo":"/OAuth/Authorization/2FA?client_id=46"}"""),
        )
        fun kind(body: String) = (LibrusParser.parseSynergiaLogin(body) as SynergiaLoginResult.Error).kind
        assertEquals(LibrusErrorKind.WRONG_CREDENTIALS, kind("""{"status":"error","errors":[{"message":"Nieprawidłowy login i/lub hasło."}]}"""))
        assertEquals(LibrusErrorKind.CAPTCHA, kind("""{"status":"error","errors":[{"message":"Potwierdź, że nie jesteś robotem"}]}"""))
        assertEquals(LibrusErrorKind.UNEXPECTED, kind("<html>"))
        assertEquals("[Timetable, Resources]", LibrusParser.topLevelKeys("""{"Timetable":{},"Resources":{}}"""))
        assertEquals("(not json, 6 chars)", LibrusParser.topLevelKeys("<html>"))
    }

    @Test
    fun `me returns student name`() {
        assertEquals("Jan Kowalski", LibrusParser.parseMe("""{"Me":{"Account":{"GroupId":8},"User":{"FirstName":"Jan","LastName":"Kowalski"}}}"""))
    }

    @Test
    fun `time parsing`() {
        assertEquals(LocalTime.of(8, 5), LibrusParser.parseTime("8:05"))
        assertEquals(LocalTime.of(14, 35), LibrusParser.parseTime("14:35:00"))
        assertNull(LibrusParser.parseTime("25:00"))
        assertTrue(LibrusParser.parseTime(null) == null)
    }
}
