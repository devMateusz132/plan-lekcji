package pl.planlekcji.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class GradeStatsTest {
    private fun grade(
        id: String,
        value: String,
        weight: Int? = 1,
        subject: String = "Matematyka",
        semester: Int = 1,
        counts: Boolean = true,
        kind: GradeKind = GradeKind.NORMAL,
    ) = Grade(id, subject, value, "sprawdzian", weight, counts, kind, semester, LocalDate.of(2026, 12, 1), null, null, null)

    @Test
    fun numericValues() {
        assertEquals(5.0, GradeStats.numericValue("5")!!, 1e-9)
        assertEquals(4.5, GradeStats.numericValue("4+")!!, 1e-9)
        assertEquals(2.75, GradeStats.numericValue("3-")!!, 1e-9)
        assertNull(GradeStats.numericValue("np"))
        assertNull(GradeStats.numericValue("+"))
        assertNull(GradeStats.numericValue("0"))
    }

    @Test
    fun weightedAverageSkipsDescriptiveAndNotCounted() {
        val grades = listOf(
            grade("1", "5", weight = 3),
            grade("2", "3", weight = 1),
            grade("3", "np"),
            grade("4", "1", counts = false),
            grade("5", "6", weight = 0),
        )
        assertEquals((5.0 * 3 + 3.0) / 4, GradeStats.average(grades)!!, 1e-9)
    }

    @Test
    fun averageWithoutWeightsIsPlainMean() {
        val grades = listOf(grade("1", "5", weight = null), grade("2", "4", weight = null))
        assertEquals(4.5, GradeStats.average(grades)!!, 1e-9)
    }

    @Test
    fun bySubjectFiltersSemesterAndKeepsSummary() {
        val grades = listOf(
            grade("1", "5", semester = 1),
            grade("2", "2", semester = 2),
            grade("3", "4", kind = GradeKind.SEMESTER_PROPOSAL),
            grade("4", "3", subject = "Fizyka", semester = 2),
        )
        val first = GradeStats.bySubject(grades, 1)
        assertEquals(listOf("Matematyka"), first.map { it.subject })
        assertEquals(listOf("1"), first.single().grades.map { it.id })
        assertEquals(listOf("3"), first.single().summary.map { it.id })
        assertEquals(2, GradeStats.bySubject(grades, null).size)
        assertEquals(2, GradeStats.defaultSemester(grades))
    }

    @Test
    fun improvementReplacesOriginalInAverageAndGroups() {
        val original = grade("1", "1").copy(improvedById = "2")
        val improvement = grade("2", "4")
        val other = grade("3", "5")
        val grades = listOf(other, improvement, original)
        assertEquals(4.5, GradeStats.average(grades)!!, 1e-9)
        assertEquals(listOf(listOf("3"), listOf("1", "2")), GradeStats.groups(grades).map { group -> group.map { it.id } })
        assertEquals(listOf("1"), GradeStats.improvedBy(improvement, grades).map { it.id })
        assertEquals(listOf("3", "2"), GradeStats.recent(grades, 5).map { it.id }.sorted().reversed())
    }

    @Test
    fun orientPutsOlderGradeFirstWhicheverSideHoldsTheLink() {
        val older = grade("10", "1").copy(date = LocalDate.of(2026, 11, 20))
        val newer = grade("11", "4").copy(date = LocalDate.of(2026, 12, 5))
        // Link po stronie poprawy (nowsza wskazuje starszą) i po stronie poprawianej oceny.
        for (pair in listOf(listOf(newer.copy(improvedById = "10"), older), listOf(newer, older.copy(improvedById = "11")))) {
            val oriented = GradeStats.orientImprovements(pair)
            assertEquals(listOf(listOf("1", "4")), GradeStats.groups(oriented).map { group -> group.map { it.value } })
            assertEquals(4.0, GradeStats.average(oriented)!!, 1e-9)
        }
    }

    @Test
    fun addedGrades() {
        val grades = listOf(grade("1", "5"), grade("2", "4"))
        assertEquals(listOf("2"), GradeStats.added(setOf("1"), grades).map { it.id })
    }
}
