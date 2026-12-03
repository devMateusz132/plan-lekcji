package pl.planlekcji.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.RoomAssignments
import pl.planlekcji.domain.SampleSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Plan lekcji z bazy. [observeLessons] i [getLessons] oddają lekcje już z salami przypisanymi
 * w ustawieniach ([RoomAssignmentStore]); w bazie zostaje zawsze to, co przyszło z Librusa.
 */
class ScheduleRepository(private val dao: LessonDao, private val rooms: RoomAssignmentStore) {

    fun observeLessons(from: LocalDate, to: LocalDate): Flow<List<Lesson>> =
        dao.observeRange(from.toEpochDay(), to.toEpochDay())
            .map { rows -> rows.map(LessonEntity::toDomain) }
            .combine(rooms.assignments, RoomAssignments::apply)

    suspend fun getLessons(from: LocalDate, to: LocalDate): List<Lesson> =
        withRooms(getLibrusLessons(from, to))

    /** Lekcje dokładnie tak, jak przyszły z Librusa (bez przypisanych sal). */
    suspend fun getLibrusLessons(from: LocalDate, to: LocalDate): List<Lesson> =
        dao.getRange(from.toEpochDay(), to.toEpochDay()).map(LessonEntity::toDomain)

    /** Nakłada sale przypisane w ustawieniach. */
    fun withRooms(lessons: List<Lesson>): List<Lesson> = RoomAssignments.apply(lessons, rooms.assignments.value)

    /** Przedmioty i sale z Librusa ze wszystkich zapisanych lekcji - do ekranu przypisywania sal. */
    fun observeSubjectRooms(): Flow<List<SubjectRoom>> = dao.observeSubjectRooms()

    suspend fun replaceLessons(from: LocalDate, to: LocalDate, lessons: List<Lesson>) =
        dao.replaceRange(from.toEpochDay(), to.toEpochDay(), lessons.map(LessonEntity::from))

    suspend fun clearAll() = dao.deleteAll()

    /**
     * Tymczasowo (do czasu logowania do Librusa): jeśli w bieżącym i następnym tygodniu
     * nie ma żadnych lekcji, wstawia przykładowy plan, żeby było co pokazać.
     * Zwraca true, gdy coś wstawiono.
     */
    suspend fun ensureSampleData(today: LocalDate): Boolean {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val lastDay = monday.plusDays(13)
        if (dao.countRange(monday.toEpochDay(), lastDay.toEpochDay()) > 0) return false
        dao.insertAll(SampleSchedule.forWeeks(monday, weeks = 2).map(LessonEntity::from))
        return true
    }
}
