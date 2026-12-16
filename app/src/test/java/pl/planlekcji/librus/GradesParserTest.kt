package pl.planlekcji.librus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.planlekcji.domain.GradeKind
import java.time.LocalDate
import java.time.LocalDateTime

class GradesParserTest {

    @Test
    fun parsesGradesWithCategoriesAndComments() {
        val categories = LibrusParser.parseGradeCategories(
            """{"Categories":[{"Id":10,"Name":"sprawdzian","Weight":3,"CountToTheAverage":true},
                {"Id":11,"Name":"aktywność","CountToTheAverage":false}]}""",
        )
        val comments = LibrusParser.parseGradeComments("""{"Comments":[{"Id":1,"Grade":{"Id":100},"Text":"Poprawa"}]}""")
        val grades = LibrusParser.parseGrades(
            """{"Grades":[
                {"Id":100,"Subject":{"Id":5},"Category":{"Id":10},"AddedBy":{"Id":7},"Grade":"4+","Date":"2026-12-01",
                 "AddDate":"2026-12-01 10:15:00","Semester":1,"IsConstituent":true,"IsSemester":false},
                {"Id":101,"Subject":{"Id":5},"Category":{"Id":11},"Grade":"+","Date":"2026-12-02","Semester":1},
                {"Id":102,"Subject":{"Id":5},"Grade":"5","Date":"2026-12-03","Semester":1,"IsSemesterProposition":true},
                {"Id":103,"Subject":{"Id":5},"Date":"2026-12-03"}
            ]}""",
            categories,
            comments,
            subjects = mapOf("5" to "Matematyka"),
            teachers = mapOf("7" to "Jan Kowalski"),
        )
        assertEquals(3, grades.size)
        val first = grades[0]
        assertEquals("Matematyka", first.subject)
        assertEquals("sprawdzian", first.category)
        assertEquals(3, first.weight)
        assertTrue(first.countsToAverage)
        assertEquals(LocalDateTime.of(2026, 12, 1, 10, 15), first.addedAt)
        assertEquals("Jan Kowalski", first.teacher)
        assertEquals("Poprawa", first.comment)
        assertFalse(grades[1].countsToAverage)
        assertNull(grades[1].weight)
        assertEquals(GradeKind.SEMESTER_PROPOSAL, grades[2].kind)
    }

    @Test
    fun parsesImprovement() {
        val grades = LibrusParser.parseGrades(
            """{"Grades":[
                {"Id":200,"Subject":{"Id":5},"Grade":"1","Date":"2026-11-20","Semester":1,"Improvement":{"Id":201,"Url":"x"}},
                {"Id":201,"Subject":{"Id":5},"Grade":"4","Date":"2026-12-05","Semester":1}
            ]}""",
            emptyMap(), emptyMap(), mapOf("5" to "Matematyka"), emptyMap(),
        )
        assertEquals("201", grades[0].improvedById)
        assertNull(grades[1].improvedById)
    }

    @Test
    fun improvementLinkedFromNewerGradeStillMarksOlderAsImproved() {
        // Librus potrafi podać link po stronie poprawy: nowsza „4” wskazuje starszą „1”.
        val grades = LibrusParser.parseGrades(
            """{"Grades":[
                {"Id":301,"Subject":{"Id":5},"Grade":"4","Date":"2026-12-05","Semester":1,"Improvement":{"Id":300,"Url":"x"}},
                {"Id":300,"Subject":{"Id":5},"Grade":"1","Date":"2026-11-20","Semester":1}
            ]}""",
            emptyMap(), emptyMap(), mapOf("5" to "Matematyka"), emptyMap(),
        )
        val byId = grades.associateBy { it.id }
        assertEquals("301", byId.getValue("300").improvedById)
        assertNull(byId.getValue("301").improvedById)
        assertEquals(
            listOf(listOf("1", "4")),
            pl.planlekcji.domain.GradeStats.groups(grades.sortedByDescending { it.date }).map { group -> group.map { it.value } },
        )
    }

    @Test
    fun parsesEvents() {
        val categories = LibrusParser.parseEventCategories("""{"Categories":[{"Id":3,"Name":"kartkówka"}]}""")
        val events = LibrusParser.parseEvents(
            """{"HomeWorks":[
                {"Id":1,"Content":"Funkcje","Date":"2026-12-15","Category":{"Id":3},"LessonNo":"2","Subject":{"Id":5},"AddDate":"2026-12-10 12:00:00"},
                {"Id":2,"Content":"Wycieczka","Date":"2026-12-16","LessonNo":null}
            ]}""",
            categories,
            subjects = mapOf("5" to "Matematyka"),
        )
        assertEquals(2, events.size)
        assertEquals(LocalDate.of(2026, 12, 15), events[0].date)
        assertEquals(2, events[0].lessonNo)
        assertEquals("kartkówka", events[0].category)
        assertEquals("Matematyka", events[0].subject)
        assertTrue(events[0].isTest)
        assertNull(events[1].lessonNo)
        assertEquals(LibrusParser.DEFAULT_EVENT_CATEGORY, events[1].category)
    }
}
