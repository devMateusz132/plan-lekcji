package pl.planlekcji.librus

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import pl.planlekcji.domain.AttendanceEntry
import pl.planlekcji.domain.AttendanceKind
import pl.planlekcji.domain.Grade
import pl.planlekcji.domain.GradeKind
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LessonStatus
import pl.planlekcji.domain.LuckyNumber
import pl.planlekcji.domain.SchoolEvent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class PortalTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
)

/** Konto ucznia podpięte do konta Librus (jedno konto Librus może mieć kilkoro dzieci). */
data class SynergiaAccount(
    val login: String,
    val accessToken: String?,
    val studentName: String?,
)

sealed interface SynergiaLoginResult {
    data class Continue(val goTo: String) : SynergiaLoginResult
    data class Error(val kind: LibrusErrorKind) : SynergiaLoginResult
}

/** Słowniki do zamiany identyfikatorów z planu na nazwy. */
data class Dictionaries(
    val subjects: Map<String, String> = emptyMap(),
    val teachers: Map<String, String> = emptyMap(),
    val classrooms: Map<String, String> = emptyMap(),
)

/** Typ wpisu frekwencji ze słownika szkoły (`Attendances/Types`). */
data class AttendanceType(val short: String, val name: String, val kind: AttendanceKind)

/** Kategoria ocen ze słownika szkoły (`Grades/Categories`). */
data class GradeCategory(val name: String, val weight: Int?, val countsToAverage: Boolean)

/**
 * Parsowanie odpowiedzi JSON portalu i API Librusa. Tolerancyjne: brakujące pola
 * nie wywracają synchronizacji, pojedyncza dziwna lekcja jest po prostu pomijana.
 */
object LibrusParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // ---------- portal.librus.pl ----------

    fun parseTokens(body: String, nowMillis: Long): PortalTokens {
        val root = root(body)
        val access = root.str("access_token") ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "no access_token")
        val refresh = root.str("refresh_token") ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "no refresh_token")
        val expiresIn = root.long("expires_in") ?: 86_400L
        return PortalTokens(access, refresh, nowMillis + expiresIn * 1000)
    }

    fun parseTokenError(body: String): LibrusErrorKind {
        val root = runCatching { root(body) }.getOrNull() ?: return LibrusErrorKind.UNEXPECTED
        val message = (root.str("hint") ?: root.str("error") ?: root.str("message")).orEmpty().lowercase()
        return when {
            "revoked" in message || "decrypt" in message || "expired" in message ||
                message == "invalid_grant" || message == "invalid_request" -> LibrusErrorKind.SESSION_EXPIRED
            else -> LibrusErrorKind.UNEXPECTED
        }
    }

    /**
     * Odpowiedź formularza logowania Synergii (`api.librus.pl/OAuth/Authorization`, action=login):
     * `{"status":"ok","goTo":"/OAuth/Authorization/2FA?client_id=46"}` albo
     * `{"status":"error","errors":[{"message":"…"}]}`.
     */
    fun parseSynergiaLogin(body: String): SynergiaLoginResult {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return SynergiaLoginResult.Error(LibrusErrorKind.UNEXPECTED)
        root.str("goTo")?.takeIf { it.isNotBlank() && root.str("status") != "error" }?.let {
            return SynergiaLoginResult.Continue(it)
        }
        val message = (root["errors"] as? JsonArray)?.firstOrNull()?.let { error ->
            (error as? JsonObject)?.str("message") ?: (error as? JsonPrimitive)?.contentOrNull
        }.orEmpty().lowercase()
        val kind = when {
            root.str("status") != "error" -> LibrusErrorKind.UNEXPECTED
            "captcha" in message || "robot" in message -> LibrusErrorKind.CAPTCHA
            "regulamin" in message || "zmień hasło" in message || "zmiany hasła" in message -> LibrusErrorKind.ACTION_REQUIRED
            "przerwa" in message -> LibrusErrorKind.MAINTENANCE
            else -> LibrusErrorKind.WRONG_CREDENTIALS
        }
        return SynergiaLoginResult.Error(kind)
    }

    /** Nazwy głównych pól JSON-a (bez wartości) — bezpieczne do logu diagnostycznego. */
    fun topLevelKeys(body: String): String {
        val element = runCatching { json.parseToJsonElement(body) }.getOrNull()
        return when (element) {
            is JsonObject -> element.keys.take(6).toString()
            is JsonArray -> "[array ${element.size}]"
            else -> "(not json, ${body.length} chars)"
        }
    }

    fun parseAccounts(body: String): List<SynergiaAccount> {
        val element = json.parseToJsonElement(body)
        val array = when (element) {
            is JsonArray -> element
            is JsonObject -> element["accounts"] as? JsonArray ?: element["Accounts"] as? JsonArray
            else -> null
        } ?: return emptyList()
        return array.mapNotNull { (it as? JsonObject)?.let(::parseAccountObject) }
    }

    fun parseAccount(body: String): SynergiaAccount {
        val root = root(body)
        val obj = root["account"] as? JsonObject ?: root
        return parseAccountObject(obj) ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "account without login")
    }

    private fun parseAccountObject(obj: JsonObject): SynergiaAccount? {
        val login = obj.str("login")?.takeIf { it.isNotBlank() } ?: return null
        return SynergiaAccount(
            login = login,
            accessToken = obj.str("accessToken")?.takeIf { it.isNotBlank() },
            studentName = obj.str("studentName")?.trim()?.takeIf { it.isNotBlank() },
        )
    }

    fun parsePortalError(httpCode: Int, body: String): LibrusException {
        val root = runCatching { root(body) }.getOrNull()
        val message = root?.let { it.str("reason") ?: it.str("message") ?: it.str("hint") ?: it.str("Code") }.orEmpty()
        val kind = when {
            "requires_an_action" in message -> LibrusErrorKind.ACCOUNT_DISCONNECTED
            "Access token is invalid" in message || httpCode == 401 -> LibrusErrorKind.SESSION_EXPIRED
            "Account not found" in message -> LibrusErrorKind.NO_STUDENT_ACCOUNTS
            httpCode == 503 -> LibrusErrorKind.MAINTENANCE
            else -> LibrusErrorKind.UNEXPECTED
        }
        return LibrusException(kind, "portal $httpCode ${message.take(80)}")
    }

    // ---------- api.librus.pl ----------

    fun parseApiError(httpCode: Int, body: String): LibrusException {
        if (httpCode == 503) return LibrusException(LibrusErrorKind.MAINTENANCE, "api 503")
        val root = runCatching { root(body) }.getOrNull()
        val code = root?.str("Code").orEmpty()
        val message = root?.str("Message").orEmpty()
        val kind = when {
            code == "TokenIsExpired" -> LibrusErrorKind.SESSION_EXPIRED
            code == "Maintenance" -> LibrusErrorKind.MAINTENANCE
            code == "AccessDeny" && "timetable is not public" in message.lowercase() -> LibrusErrorKind.TIMETABLE_NOT_PUBLIC
            httpCode == 401 -> LibrusErrorKind.SESSION_EXPIRED
            else -> LibrusErrorKind.UNEXPECTED
        }
        return LibrusException(kind, "api $httpCode $code")
    }

    fun parseSubjects(body: String): Map<String, String> =
        idMap(body, "Subjects") { it.str("Name") }

    fun parseUsers(body: String): Map<String, String> =
        idMap(body, "Users") { personName(it) }

    fun parseClassrooms(body: String): Map<String, String> =
        idMap(body, "Classrooms") { it.str("Symbol")?.takeIf { s -> s.isNotBlank() } ?: it.str("Name") }

    fun parseMe(body: String): String? {
        val me = root(body)["Me"] as? JsonObject ?: return null
        val user = me["User"] as? JsonObject ?: me["Account"] as? JsonObject ?: return null
        return personName(user)
    }

    /**
     * Szczęśliwy numerek z `LuckyNumbers`: `{"LuckyNumber": {"LuckyNumber": 12, "LuckyNumberDay": "2026-12-04"}}`.
     * Null, gdy szkoła go nie losuje albo numerek jest pusty.
     */
    fun parseLuckyNumber(body: String): LuckyNumber? {
        val obj = root(body)["LuckyNumber"] as? JsonObject ?: return null
        val number = obj.int("LuckyNumber")?.takeIf { it > 0 } ?: return null
        val day = obj.str("LuckyNumberDay")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() } ?: return null
        return LuckyNumber(number, day)
    }

    /** Klasa ucznia z `Classes`: numer i symbol, np. 4 i „Tc” → „4Tc” (null, gdy ich brak). */
    fun parseClass(body: String): String? {
        val root = root(body)
        val cls = root["Class"] as? JsonObject
            ?: (root["Classes"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: return null
        val number = cls.str("Number")?.trim().orEmpty()
        val symbol = cls.str("Symbol")?.trim().orEmpty()
        return (number + symbol).takeIf { symbol.isNotEmpty() }
    }

    fun parseTimetable(body: String, dictionaries: Dictionaries): List<Lesson> {
        val timetable = root(body)["Timetable"] as? JsonObject ?: return emptyList()
        val lessons = mutableListOf<Lesson>()
        for ((dateText, day) in timetable) {
            val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: continue
            val slots = day as? JsonArray ?: continue
            for (slot in slots) {
                val entries = when (slot) {
                    is JsonArray -> slot
                    is JsonObject -> listOf(slot)
                    else -> continue
                }
                entries.forEach { entry ->
                    (entry as? JsonObject)?.let { parseLesson(date, it, dictionaries) }?.let(lessons::add)
                }
            }
        }
        return lessons.sortedWith(compareBy({ it.date }, { it.start }, { it.number }))
    }

    private fun parseLesson(date: LocalDate, obj: JsonObject, d: Dictionaries): Lesson? {
        val number = obj.int("LessonNo") ?: return null
        val start = parseTime(obj.str("HourFrom")) ?: return null
        val end = parseTime(obj.str("HourTo")) ?: return null
        val canceled = obj.bool("IsCanceled")
        val substitution = obj.bool("IsSubstitutionClass")
        val status = when {
            canceled -> LessonStatus.CANCELED // także lekcja przeniesiona na inny termin
            substitution -> LessonStatus.SUBSTITUTION
            else -> LessonStatus.NORMAL
        }
        val subject = refName(obj, "Subject", d.subjects) { it.str("Name") }
            ?: refName(obj, "OrgSubject", d.subjects) { it.str("Name") }
            ?: "Lekcja"
        val teacher = refName(obj, "Teacher", d.teachers, ::personName)
            ?: refName(obj, "OrgTeacher", d.teachers, ::personName)
        val room = refName(obj, "Classroom", d.classrooms) { it.str("Symbol") ?: it.str("Name") }
            ?: refName(obj, "OrgClassroom", d.classrooms) { it.str("Symbol") ?: it.str("Name") }
        return Lesson(date, number, start, end, subject, room, teacher, status)
    }

    /** Pole typu `{"Id": 12, "Url": ...}` → nazwa ze słownika albo z samego obiektu. */
    private fun refName(
        obj: JsonObject,
        key: String,
        dictionary: Map<String, String>,
        inline: (JsonObject) -> String?,
    ): String? {
        val ref = obj[key] as? JsonObject ?: return null
        return ref.str("Id")?.let(dictionary::get)?.takeIf { it.isNotBlank() }
            ?: inline(ref)?.takeIf { it.isNotBlank() }
    }

    private fun personName(obj: JsonObject): String? =
        listOfNotNull(obj.str("FirstName"), obj.str("LastName"))
            .joinToString(" ")
            .trim()
            .takeIf { it.isNotBlank() }

    private fun idMap(body: String, key: String, name: (JsonObject) -> String?): Map<String, String> {
        val array = root(body)[key] as? JsonArray ?: return emptyMap()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("Id") ?: return@mapNotNull null
            name(obj)?.trim()?.takeIf { it.isNotBlank() }?.let { id to it }
        }.toMap()
    }

    // ---------- oceny ----------

    /** `Grades/Categories`: id kategorii → nazwa, waga i czy liczy się do średniej. */
    fun parseGradeCategories(body: String): Map<String, GradeCategory> {
        val array = root(body)["Categories"] as? JsonArray ?: return emptyMap()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("Id") ?: return@mapNotNull null
            id to GradeCategory(
                name = obj.str("Name")?.trim().orEmpty(),
                weight = obj.int("Weight"),
                countsToAverage = obj.primitive("CountToTheAverage")?.let { obj.bool("CountToTheAverage") } ?: true,
            )
        }.toMap()
    }

    /** `Grades/Comments`: id oceny → komentarz nauczyciela. */
    fun parseGradeComments(body: String): Map<String, String> {
        val array = root(body)["Comments"] as? JsonArray ?: return emptyMap()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val grade = (obj["Grade"] as? JsonObject)?.str("Id") ?: return@mapNotNull null
            obj.str("Text")?.trim()?.takeIf { it.isNotBlank() }?.let { grade to it }
        }.toMap()
    }

    /** `Grades`: wszystkie oceny ucznia z bieżącego roku szkolnego. */
    fun parseGrades(
        body: String,
        categories: Map<String, GradeCategory>,
        comments: Map<String, String>,
        subjects: Map<String, String>,
        teachers: Map<String, String>,
    ): List<Grade> {
        val array = root(body)["Grades"] as? JsonArray ?: return emptyList()
        val parsed = array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("Id") ?: return@mapNotNull null
            val value = obj.str("Grade")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val date = obj.str("Date")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
                ?: return@mapNotNull null
            val category = (obj["Category"] as? JsonObject)?.str("Id")?.let(categories::get)
            val kind = when {
                obj.bool("IsFinal") -> GradeKind.FINAL
                obj.bool("IsFinalProposition") -> GradeKind.FINAL_PROPOSAL
                obj.bool("IsSemester") -> GradeKind.SEMESTER
                obj.bool("IsSemesterProposition") -> GradeKind.SEMESTER_PROPOSAL
                else -> GradeKind.NORMAL
            }
            val constituent = obj.primitive("IsConstituent")?.let { obj.bool("IsConstituent") } ?: true
            Grade(
                id = id,
                subject = (obj["Subject"] as? JsonObject)?.str("Id")?.let(subjects::get)?.takeIf { it.isNotBlank() } ?: OTHER_SUBJECT,
                value = value,
                category = category?.name.orEmpty(),
                weight = category?.weight,
                countsToAverage = constituent && (category?.countsToAverage ?: true),
                kind = kind,
                semester = obj.int("Semester")?.takeIf { it == 1 || it == 2 } ?: 1,
                date = date,
                addedAt = parseDateTime(obj.str("AddDate")),
                teacher = (obj["AddedBy"] as? JsonObject)?.str("Id")?.let(teachers::get),
                comment = comments[id],
                // Para poprawy: `"Improvement": {"Id": 123}`. Kierunek ustala orientImprovements.
                improvedById = (obj["Improvement"] as? JsonObject)?.str("Id")?.takeIf { it.isNotBlank() && it != id },
            )
        }
        return orientImprovements(parsed)
    }

    /**
     * Librus łączy poprawę z poprawianą oceną polem `Improvement`, ale nie zawsze po tej stronie,
     * której się spodziewamy. Kierunek ustalamy więc po czasie: w każdej połączonej parze starsza
     * ocena jest poprawiana, a nowsza jest poprawą. Link do oceny spoza listy zostaje bez zmian.
     */
    private fun orientImprovements(grades: List<Grade>): List<Grade> {
        val byId = grades.associateBy { it.id }
        val order = compareBy<Grade>({ it.date }, { it.addedAt ?: it.date.atStartOfDay() }, { it.id.toLongOrNull() ?: Long.MAX_VALUE })
        val improvedBy = HashMap<String, String?>()
        for (g in grades) {
            val other = g.improvedById?.let(byId::get) ?: continue
            val (older, newer) = if (order.compare(g, other) <= 0) g to other else other to g
            improvedBy.putIfAbsent(g.id, null)
            improvedBy.putIfAbsent(other.id, null)
            improvedBy[older.id] = newer.id
        }
        if (improvedBy.isEmpty()) return grades
        return grades.map { g -> if (g.id in improvedBy) g.copy(improvedById = improvedBy[g.id]) else g }
    }

    // ---------- terminarz ----------

    /** `HomeWorks/Categories`: id kategorii wpisu terminarza → nazwa („sprawdzian”, „kartkówka”). */
    fun parseEventCategories(body: String): Map<String, String> =
        idMap(body, "Categories") { it.str("Name") }

    /** `HomeWorks`: wpisy terminarza klasy (sprawdziany, kartkówki i inne). */
    fun parseEvents(body: String, categories: Map<String, String>, subjects: Map<String, String>): List<SchoolEvent> {
        val array = root(body)["HomeWorks"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("Id") ?: return@mapNotNull null
            val date = obj.str("Date")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
                ?: return@mapNotNull null
            SchoolEvent(
                id = id,
                date = date,
                lessonNo = obj.int("LessonNo"),
                subject = (obj["Subject"] as? JsonObject)?.str("Id")?.let(subjects::get)?.takeIf { it.isNotBlank() },
                category = (obj["Category"] as? JsonObject)?.str("Id")?.let(categories::get)?.trim()?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_EVENT_CATEGORY,
                content = obj.str("Content")?.trim().orEmpty(),
                addedAt = parseDateTime(obj.str("AddDate")),
            )
        }
    }

    /** Wpis terminarza bez kategorii. */
    const val DEFAULT_EVENT_CATEGORY = "wydarzenie"

    /** „2026-12-11 10:15:00” → data i godzina (null przy innym formacie). */
    internal fun parseDateTime(text: String?): LocalDateTime? {
        val value = text?.trim()?.takeIf { it.length >= 16 } ?: return null
        return runCatching { LocalDateTime.parse(value.take(19).replace(' ', 'T')) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(value.take(16).replace(' ', 'T')) }.getOrNull()
    }

    // ---------- frekwencja ----------

    /** `Attendances/Types`: id typu → skrót, nazwa i rodzaj (według typu standardowego Librusa). */
    fun parseAttendanceTypes(body: String): Map<String, AttendanceType> {
        val array = root(body)["Types"] as? JsonArray ?: return emptyMap()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("Id") ?: return@mapNotNull null
            val standard = (obj["StandardType"] as? JsonObject)?.str("Id")
            val name = obj.str("Name")?.trim().orEmpty()
            val short = obj.str("Short")?.trim()?.takeIf { it.isNotBlank() } ?: name.take(3).lowercase()
            id to AttendanceType(short, name, attendanceKind(standard ?: id))
        }.toMap()
    }

    /** `Lessons`: id lekcji (przedmiot + nauczyciel + klasa) → id przedmiotu. */
    fun parseLessonSubjects(body: String): Map<String, String> {
        val array = root(body)["Lessons"] as? JsonArray ?: return emptyMap()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("Id") ?: return@mapNotNull null
            val subject = (obj["Subject"] as? JsonObject)?.str("Id") ?: return@mapNotNull null
            id to subject
        }.toMap()
    }

    /** `Attendances`: wszystkie wpisy frekwencji ucznia z bieżącego roku szkolnego. */
    fun parseAttendances(
        body: String,
        types: Map<String, AttendanceType>,
        lessonSubjects: Map<String, String>,
        subjects: Map<String, String>,
    ): List<AttendanceEntry> {
        val array = root(body)["Attendances"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("Id") ?: return@mapNotNull null
            val date = obj.str("Date")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
                ?: return@mapNotNull null
            val typeId = (obj["Type"] as? JsonObject)?.str("Id") ?: return@mapNotNull null
            val type = types[typeId]
                ?: AttendanceType(short = "?", name = "", kind = attendanceKind(typeId))
            val subject = (obj["Lesson"] as? JsonObject)?.str("Id")
                ?.let(lessonSubjects::get)
                ?.let(subjects::get)
                ?.takeIf { it.isNotBlank() }
                ?: OTHER_SUBJECT
            AttendanceEntry(
                id = id,
                date = date,
                lessonNo = obj.int("LessonNo") ?: 0,
                subject = subject,
                kind = type.kind,
                short = type.short,
                typeName = type.name,
                semester = obj.int("Semester")?.takeIf { it == 1 || it == 2 } ?: 1,
            )
        }
    }

    /** Typy standardowe Librusa: 1 nb, 2 sp, 3 u, 4 zw, 100 ob. Własne typy szkoły bez typu standardowego — obecność. */
    internal fun attendanceKind(standardId: String): AttendanceKind = when (standardId) {
        "1" -> AttendanceKind.ABSENT
        "2" -> AttendanceKind.LATE
        "3" -> AttendanceKind.EXCUSED
        "4" -> AttendanceKind.RELEASED
        else -> AttendanceKind.PRESENT
    }

    /** Wpis bez lekcji (np. wycieczka całej klasy). */
    const val OTHER_SUBJECT = "Inne"

    internal fun parseTime(text: String?): LocalTime? {
        val parts = text?.trim()?.split(":") ?: return null
        if (parts.size < 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        return runCatching { LocalTime.of(hour, minute) }.getOrNull()
    }

    private fun root(body: String): JsonObject =
        json.parseToJsonElement(body) as? JsonObject
            ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "expected JSON object")

    private fun JsonObject.primitive(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

    private fun JsonObject.str(key: String): String? = primitive(key)?.contentOrNull

    private fun JsonObject.long(key: String): Long? =
        primitive(key)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }

    private fun JsonObject.int(key: String): Int? = long(key)?.toInt()

    private fun JsonObject.bool(key: String): Boolean =
        primitive(key)?.let { it.booleanOrNull ?: (it.contentOrNull == "1") } ?: false
}
