package pl.planlekcji.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate

/** Jeden wpis rozpiski: dzień, numer lekcji, przedmiot i sala (null oznacza lekcję bez sali). */
data class PresetLesson(
    val day: DayOfWeek,
    val number: Int,
    val subject: String,
    val teacher: String?,
    val room: String?,
    val group: Int?,
    /** Nazwa pokazywana w aplikacji zamiast nazwy z Librusa (np. „Zajęcia dodatkowe”). */
    val name: String?,
)

/** Rozpiska sal jednej klasy, plik presets/<klasa>/<rok>.json albo presets/<klasa>.json w repozytorium aplikacji. */
data class RoomPreset(val className: String, val updated: String, val lessons: List<PresetLesson>)

class PresetFormatException(message: String) : Exception(message)

/**
 * Wczytywanie rozpiski sal i nakładanie jej na plan z Librusa.
 *
 * Grupy nie trzeba znać z góry: plan z Librusa ma tylko lekcje danego ucznia, więc z kilku wpisów
 * rozpiski na ten sam dzień i numer lekcji wybieramy ten, którego nauczyciel i przedmiot pasują
 * do lekcji z Librusa. Gdy nie da się wybrać jednoznacznie, zostaje sala z Librusa.
 */
object RoomPresets {

    private val json = Json { ignoreUnknownKeys = true }

    private val days = mapOf(
        "pon" to DayOfWeek.MONDAY,
        "wt" to DayOfWeek.TUESDAY,
        "śr" to DayOfWeek.WEDNESDAY,
        "sr" to DayOfWeek.WEDNESDAY,
        "czw" to DayOfWeek.THURSDAY,
        "pt" to DayOfWeek.FRIDAY,
        "sob" to DayOfWeek.SATURDAY,
    )

    /** Porównanie nazw klas: bez spacji i bez wielkości liter („4 Tc” to to samo co „4tc”). */
    fun classKey(name: String): String = name.filterNot(Char::isWhitespace).lowercase()

    /**
     * Pliki rozpiski w kolejności szukania (bez „.json”): najpierw na dany rok, potem bez roku.
     * Rok zmienia się tydzień wcześniej, w przerwie świątecznej, bo aplikacja pokazuje też następny tydzień.
     */
    fun paths(className: String, today: LocalDate): List<String> {
        val name = className.filterNot(Char::isWhitespace)
        return listOf("$name/${today.plusDays(7).year}", name)
    }

    /** Rzuca [PresetFormatException] z opisem pierwszego błędu (pokazywany w CI i w aplikacji). */
    fun parse(text: String): RoomPreset {
        val root = runCatching { json.parseToJsonElement(text) as JsonObject }
            .getOrElse { throw PresetFormatException("To nie jest poprawny JSON: ${it.message}") }
        val className = root.text("class")?.takeIf { it.isNotBlank() } ?: throw PresetFormatException("Brak pola \"class\"")
        val updated = root.text("updated") ?: throw PresetFormatException("Brak pola \"updated\"")
        val array = root["lessons"] as? JsonArray ?: throw PresetFormatException("Brak listy \"lessons\"")
        val lessons = array.mapIndexed { index, element ->
            val where = "lessons[$index]"
            val obj = element as? JsonObject ?: throw PresetFormatException("$where: to nie jest obiekt")
            val dayText = obj.text("day") ?: throw PresetFormatException("$where: brak pola \"day\"")
            val day = days[dayText.trim().lowercase()]
                ?: throw PresetFormatException("$where: nieznany dzień \"$dayText\" (dozwolone: pon, wt, śr, czw, pt, sob)")
            val number = (obj["lesson"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 0..15 }
                ?: throw PresetFormatException("$where: \"lesson\" musi być numerem lekcji 0-15")
            val subject = obj.text("subject")?.takeIf { it.isNotBlank() } ?: throw PresetFormatException("$where: brak pola \"subject\"")
            if ("room" !in obj) throw PresetFormatException("$where: brak pola \"room\" (dla lekcji bez sali wpisz null)")
            val room = when (val value = obj["room"]) {
                JsonNull -> null
                is JsonPrimitive -> value.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw PresetFormatException("$where: pusta sala (dla lekcji bez sali wpisz null)")
                else -> throw PresetFormatException("$where: \"room\" musi być tekstem albo null")
            }
            val group = when (val value = obj["group"]) {
                null, JsonNull -> null
                else -> (value as? JsonPrimitive)?.intOrNull ?: throw PresetFormatException("$where: \"group\" musi być liczbą")
            }
            PresetLesson(day, number, subject.trim(), obj.text("teacher")?.trim(), room, group, obj.text("name")?.trim())
        }
        return RoomPreset(className.trim(), updated.trim(), lessons)
    }

    /** Nakłada rozpiskę na lekcje z Librusa. */
    fun apply(lessons: List<Lesson>, preset: RoomPreset?): List<Lesson> {
        if (preset == null) return lessons
        val bySlot = preset.lessons.groupBy { it.day to it.number }
        return lessons.map { lesson ->
            val entry = match(lesson, bySlot[lesson.date.dayOfWeek to lesson.number].orEmpty()) ?: return@map lesson
            if (lesson.status == LessonStatus.SUBSTITUTION) {
                // Zastępstwo: przedmiot i sala z Librusa; rozpiska uzupełnia tylko brakującą salę.
                if (lesson.room != null || entry.room == null) lesson else lesson.copy(room = entry.room)
            } else {
                lesson.copy(subject = entry.name ?: lesson.subject, room = entry.room)
            }
        }
    }

    /** Grupa ucznia wywnioskowana z lekcji grupowych w jego planie (null, gdy nie da się ustalić). */
    fun detectGroup(lessons: List<Lesson>, preset: RoomPreset): Int? {
        val bySlot = preset.lessons.groupBy { it.day to it.number }
        val votes = lessons
            .filter { it.status == LessonStatus.NORMAL }
            .mapNotNull { lesson -> match(lesson, bySlot[lesson.date.dayOfWeek to lesson.number].orEmpty())?.group }
            .groupingBy { it }.eachCount()
        val best = votes.maxByOrNull { it.value } ?: return null
        return best.key.takeIf { votes.values.count { it == best.value } == 1 }
    }

    private fun match(lesson: Lesson, candidates: List<PresetLesson>): PresetLesson? {
        if (candidates.size <= 1) return candidates.firstOrNull()
        val scored = candidates.map { it to score(lesson, it) }
        val best = scored.maxOf { it.second }
        if (best == 0) return null
        return scored.filter { it.second == best }.singleOrNull()?.first
    }

    private fun score(lesson: Lesson, entry: PresetLesson): Int =
        (if (teacherMatches(entry.teacher, lesson.teacher)) 2 else 0) +
            (if (subjectMatches(entry.subject, lesson.subject)) 1 else 0)

    /** „Stępień A” pasuje do „Anna Stępień”: nazwisko i (jeśli podana) pierwsza litera imienia. */
    fun teacherMatches(preset: String?, librus: String?): Boolean {
        if (preset == null || librus == null) return false
        val presetWords = words(preset)
        val librusWords = words(librus)
        if (presetWords.isEmpty() || librusWords.isEmpty()) return false
        val surname = presetWords.first()
        if (surname !in librusWords) return false
        val initial = presetWords.getOrNull(1)?.firstOrNull() ?: return true
        return librusWords.any { it != surname && it.first() == initial }
    }

    /**
     * Skrót z planu szkoły a pełna nazwa z Librusa: „tworz. str. i aplik. inter.” pasuje do
     * „Tworzenie stron i aplikacji internetowych”, a „WF” do „Wychowanie fizyczne”.
     */
    fun subjectMatches(preset: String, librus: String): Boolean {
        val short = words(preset)
        val full = words(librus)
        if (short.isEmpty() || full.isEmpty()) return false
        if (short.size == 1 && short[0].length in 2..4 && full.size >= 2 && full.joinToString("") { it.take(1) } == short[0]) return true
        if (short.size > full.size) return false
        return short.indices.all { full[it].startsWith(short[it]) }
    }

    private fun words(text: String): List<String> =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}"), "")
            .replace('ł', 'l')
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
