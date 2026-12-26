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

/** Z czego policzona jest średnia na górze ekranu ocen. */
enum class OverallKind {
    /** Same wystawione oceny śródroczne albo roczne. */
    ISSUED,

    /** Część przedmiotów (albo wszystkie) ma na razie tylko propozycję. */
    PREDICTED,

    /** Nie ma ani ocen, ani propozycji: średnia ze średnich ocen cząstkowych. */
    PARTIAL,
}

/** Średnia na górze ekranu ocen: śródroczna dla semestru, roczna dla całego roku. */
data class OverallAverage(
    val value: Double?,
    val kind: OverallKind,
    /** Z ilu przedmiotów ją policzono i ile przedmiotów mogło się do niej liczyć. */
    val counted: Int,
    val total: Int,
    /** Ile z policzonych ocen to propozycje. */
    val proposals: Int = 0,
    /** Pominięto ocenę z religii albo etyki. */
    val withoutReligion: Boolean = false,
)

object GradeStats {
    private val pattern = Regex("""^\s*([0-6])\s*([+-])?\s*$""")
    private val religionOrEthics = Regex("""^\s*(religi.*|etyka(\s*/.*)?)\s*$""", RegexOption.IGNORE_CASE)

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

    /**
     * Średnia na górę ekranu: z ocen śródrocznych dla semestru, z rocznych dla całego roku ([semester] null).
     * Przedmiot bez wystawionej oceny wchodzi z propozycją, a gdy nie ma nawet propozycji, jest pomijany.
     * Religia i etyka nie liczą się do średniej (rozporządzenie MEN, od 1 września 2024).
     * Bez żadnych ocen i propozycji zostaje średnia ze średnich ocen cząstkowych.
     */
    fun overall(subjects: List<SubjectGrades>, semester: Int?): OverallAverage {
        val issuedKind = if (semester == null) GradeKind.FINAL else GradeKind.SEMESTER
        val proposalKind = if (semester == null) GradeKind.FINAL_PROPOSAL else GradeKind.SEMESTER_PROPOSAL
        val (religion, counted) = subjects.partition { religionOrEthics.matches(it.subject) }
        // Wystawiona ocena zawsze wygrywa z propozycją, także opisowa („nkl”), która nie ma wartości.
        val picked = counted
            .mapNotNull { latest(it.summary, issuedKind) ?: latest(it.summary, proposalKind) }
            .filter { it.numeric != null }
        if (picked.isNotEmpty()) {
            val proposals = picked.count { it.kind == proposalKind }
            return OverallAverage(
                value = picked.map { it.numeric!! }.average(),
                kind = if (proposals == 0) OverallKind.ISSUED else OverallKind.PREDICTED,
                counted = picked.size,
                total = counted.size,
                proposals = proposals,
                withoutReligion = religion.any { subject -> subject.summary.any { it.kind == issuedKind || it.kind == proposalKind } },
            )
        }
        val averages = subjects.mapNotNull { it.average }
        return OverallAverage(
            value = if (averages.isEmpty()) null else averages.average(),
            kind = OverallKind.PARTIAL,
            counted = averages.size,
            total = subjects.size,
        )
    }

    /** Najnowsza ocena danego rodzaju (ocenę śródroczną lub roczną też można poprawić). */
    private fun latest(grades: List<Grade>, kind: GradeKind): Grade? =
        grades.filter { it.kind == kind }.maxWithOrNull(byTime)

    /** Domyślnie bieżący semestr: drugi, gdy są już w nim jakieś oceny. */
    fun defaultSemester(grades: List<Grade>): Int = if (grades.any { it.semester == 2 && it.kind == GradeKind.NORMAL }) 2 else 1

    /** Oceny, których nie było przy poprzedniej synchronizacji (do powiadomienia). */
    fun added(previousIds: Set<String>, current: List<Grade>): List<Grade> =
        current.filter { it.id !in previousIds }.sortedWith(compareBy({ it.subject }, { it.date }))

    /**
     * Ustawia poprawy po czasie: oceny połączone przez [Grade.improvedById] tworzą jeden ciąg od
     * najstarszej do najnowszej, a każda jest poprawiona przez następną. Librus podaje to powiązanie
     * raz po jednej, raz po drugiej stronie, a kilka poprawek może wskazywać tę samą ocenę. Od tego
     * zależy kolejność w nawiasie („[1 4]”: najpierw stara ocena) i to, że do średniej liczy się tylko
     * ostatnia poprawa. Link do oceny spoza listy jest usuwany, żeby poprawa nie wypadła ze średniej.
     */
    fun orientImprovements(grades: List<Grade>): List<Grade> {
        if (grades.none { it.improvedById != null }) return grades
        val byId = grades.associateBy { it.id }
        val links = HashMap<String, MutableList<String>>()
        for (g in grades) {
            val other = g.improvedById?.takeIf { it != g.id && it in byId } ?: continue
            links.getOrPut(g.id) { mutableListOf() }.add(other)
            links.getOrPut(other) { mutableListOf() }.add(g.id)
        }
        val improvedBy = HashMap<String, String>()
        val seen = HashSet<String>()
        for (start in links.keys) {
            if (!seen.add(start)) continue
            val linked = mutableListOf(start)
            var index = 0
            while (index < linked.size) {
                links.getValue(linked[index++]).forEach { if (seen.add(it)) linked.add(it) }
            }
            linked.map(byId::getValue).sortedWith(byTime).zipWithNext { older, newer -> improvedBy[older.id] = newer.id }
        }
        return grades.map { g -> if (g.improvedById == improvedBy[g.id]) g else g.copy(improvedById = improvedBy[g.id]) }
    }

    /** Od najstarszej oceny; przy tej samej dacie decyduje czas wpisania, a potem numer oceny. */
    private val byTime: Comparator<Grade> =
        compareBy({ it.date }, { it.addedAt ?: it.date.atStartOfDay() }, { it.id.toLongOrNull() ?: Long.MAX_VALUE })

    /** Ostatnio wpisane oceny (do sekcji „Ostatnie oceny”). */
    fun recent(grades: List<Grade>, limit: Int): List<Grade> =
        grades.filter { it.improvedById == null }.sortedWith(compareByDescending<Grade> { it.addedAt ?: it.date.atStartOfDay() }).take(limit)
}
