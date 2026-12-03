package pl.planlekcji.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.RoomPresets
import pl.planlekcji.domain.SampleSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Plan lekcji z bazy. [observeLessons] i [getLessons] oddają lekcje już z salami z rozpiski klasy
 * ([RoomPresetStore]); w bazie zostaje zawsze to, co przyszło z Librusa.
 */
class ScheduleRepository(private val dao: LessonDao, private val presets: RoomPresetStore) {

    private val activePreset = presets.state.map { it.active }.distinctUntilChanged()

    fun observeLessons(from: LocalDate, to: LocalDate): Flow<List<Lesson>> =
        observeLibrusLessons(from, to).combine(activePreset, RoomPresets::apply)

    /** Lekcje dokładnie tak, jak przyszły z Librusa (bez rozpiski sal). */
    fun observeLibrusLessons(from: LocalDate, to: LocalDate): Flow<List<Lesson>> =
        dao.observeRange(from.toEpochDay(), to.toEpochDay())
            .map { rows -> rows.map(LessonEntity::toDomain) }

    suspend fun getLessons(from: LocalDate, to: LocalDate): List<Lesson> =
        withRooms(getLibrusLessons(from, to))

    /** Lekcje dokładnie tak, jak przyszły z Librusa (bez rozpiski sal). */
    suspend fun getLibrusLessons(from: LocalDate, to: LocalDate): List<Lesson> =
        dao.getRange(from.toEpochDay(), to.toEpochDay()).map(LessonEntity::toDomain)

    /** Nakłada sale z rozpiski klasy (gdy jest włączona i pasuje do klasy ucznia). */
    fun withRooms(lessons: List<Lesson>): List<Lesson> = RoomPresets.apply(lessons, presets.state.value.active)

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
