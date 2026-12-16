package pl.planlekcji.domain

import java.time.LocalDate
import java.time.LocalDateTime

/** Rodzaj oceny w Librusie: zwykła cząstkowa albo ocena (lub propozycja) śródroczna i roczna. */
enum class GradeKind { NORMAL, SEMESTER_PROPOSAL, SEMESTER, FINAL_PROPOSAL, FINAL }

data class Grade(
    val id: String,
    val subject: String,
    /** Ocena tak, jak wpisał ją nauczyciel: „5”, „4+”, „3-”, „np”, „+”. */
    val value: String,
    /** Kategoria, np. „sprawdzian”, „kartkówka”, „aktywność”. */
    val category: String,
    /** Waga z kategorii; null, gdy szkoła nie używa średniej ważonej (wtedy liczy się jak 1). */
    val weight: Int?,
    val countsToAverage: Boolean,
    val kind: GradeKind,
    val semester: Int,
    val date: LocalDate,
    val addedAt: LocalDateTime?,
    val teacher: String?,
    val comment: String?,
    /** Id oceny, która poprawia tę ocenę (w Librusie para w nawiasie, np. „[1 4]”); null, gdy nie poprawiona. */
    val improvedById: String? = null,
) {
    /** Wartość liczbowa do średniej albo null dla ocen opisowych („np”, „+”, „bz”). */
    val numeric: Double? get() = GradeStats.numericValue(value)
}

/** Oceny jednego przedmiotu w wybranym okresie. */
data class SubjectGrades(
    val subject: String,
    /** Oceny cząstkowe od najnowszej. */
    val grades: List<Grade>,
    val average: Double?,
    /** Propozycje i oceny śródroczne oraz roczne. */
    val summary: List<Grade>,
)

object GradeStats {
    private val pattern = Regex("""^\s*([0-6])\s*([+-])?\s*$""")

    /**
     * „5” to 5, „4+” to 4,5, „3-” to 2,75 (tak liczy większość szkół w Librusie).
     * Oceny opisowe i plusy/minusy bez cyfry nie wchodzą do średniej.
     */
    fun numericValue(text: String): Double? {
        val match = pattern.matchEntire(text) ?: return null
        val base = match.groupValues[1].toDouble()
        if (base == 0.0) return null
        return when (match.groupValues[2]) {
            "+" -> base + 0.5
            "-" -> base - 0.25
            else -> base
        }
    }

    /**
     * Oceny liczone do średniej: cząstkowe, z wartością liczbową, z kategorii liczonej do średniej.
     * Ocena poprawiona nie liczy się, zamiast niej liczy się poprawa.
     */
    fun countable(grades: List<Grade>): List<Grade> =
        grades.filter {
            it.kind == GradeKind.NORMAL && it.countsToAverage && it.numeric != null && (it.weight ?: 1) > 0 && it.improvedById == null
        }

    /**
     * Oceny do pokazania obok siebie: poprawa razem z ocenami, które poprawia, jak w Librusie „[1 4]”.
     * Każda grupa jest od najstarszej do najnowszej i stoi w miejscu najnowszej oceny z [grades].
     */
    fun groups(grades: List<Grade>): List<List<Grade>> {
        val ids = grades.map { it.id }.toSet()
        val originalOf = grades.filter { it.improvedById != null }.associateBy { it.improvedById!! }
        return grades
            .filterNot { it.improvedById != null && it.improvedById in ids }
            .map { latest ->
                val chain = mutableListOf(latest)
                var current = latest
                while (true) {
                    val older = originalOf[current.id]?.takeIf { it !in chain } ?: break
                    chain.add(0, older)
                    current = older
                }
                chain
            }
    }

    /** Oceny poprawione przez [grade] (od najstarszej), szukane w [all]. */
    fun improvedBy(grade: Grade, all: List<Grade>): List<Grade> =
        groups(all).firstOrNull { it.last().id == grade.id }?.dropLast(1).orEmpty()

    /** Średnia ważona (bez wag w szkole: zwykła). Null, gdy nie ma ocen do średniej. */
    fun average(grades: List<Grade>): Double? = weighted(countable(grades).map { it.numeric!! to (it.weight ?: 1) })

    private fun weighted(values: List<Pair<Double, Int>>): Double? {
        val weights = values.sumOf { it.second }
        if (weights <= 0) return null
        return values.sumOf { it.first * it.second } / weights
    }

    /** [semester] 1 albo 2; null oznacza cały rok. Przedmioty alfabetycznie. */
    fun bySubject(grades: List<Grade>, semester: Int?): List<SubjectGrades> =
        grades.filter { semester == null || it.semester == semester || it.kind == GradeKind.FINAL || it.kind == GradeKind.FINAL_PROPOSAL }
            .groupBy { it.subject }
            .map { (subject, list) ->
                val normal = list.filter { it.kind == GradeKind.NORMAL && (semester == null || it.semester == semester) }
                    .sortedWith(compareByDescending<Grade> { it.date }.thenByDescending { it.addedAt })
                SubjectGrades(
                    subject = subject,
                    grades = normal,
                    average = average(normal),
                    summary = list.filter { it.kind != GradeKind.NORMAL }.sortedBy { it.kind.ordinal },
                )
            }
            .filter { it.grades.isNotEmpty() || it.summary.isNotEmpty() }
            .sortedBy { it.subject.lowercase() }

    /** Średnia ze średnich przedmiotów (tak liczy ją Librus w podsumowaniu). */
    fun overall(subjects: List<SubjectGrades>): Double? {
        val averages = subjects.mapNotNull { it.average }
        return if (averages.isEmpty()) null else averages.average()
    }

    /** Domyślnie bieżący semestr: drugi, gdy są już w nim jakieś oceny. */
    fun defaultSemester(grades: List<Grade>): Int = if (grades.any { it.semester == 2 && it.kind == GradeKind.NORMAL }) 2 else 1

    /** Oceny, których nie było przy poprzedniej synchronizacji (do powiadomienia). */
    fun added(previousIds: Set<String>, current: List<Grade>): List<Grade> =
        current.filter { it.id !in previousIds }.sortedWith(compareBy({ it.subject }, { it.date }))

    /**
     * Ustawia pary poprawy po czasie: w każdej parze połączonej przez [Grade.improvedById] starsza
     * ocena jest poprawiana, a nowsza jest poprawą. Librus podaje to powiązanie raz po jednej, raz
     * po drugiej stronie, a od tego zależy kolejność w nawiasie („[1 4]”: najpierw stara ocena)
     * i to, która ocena liczy się do średniej. Link do oceny spoza listy zostaje bez zmian.
     */
    fun orientImprovements(grades: List<Grade>): List<Grade> {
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

    /** Ostatnio wpisane oceny (do sekcji „Ostatnie oceny”). */
    fun recent(grades: List<Grade>, limit: Int): List<Grade> =
        grades.filter { it.improvedById == null }.sortedWith(compareByDescending<Grade> { it.addedAt ?: it.date.atStartOfDay() }).take(limit)
}
