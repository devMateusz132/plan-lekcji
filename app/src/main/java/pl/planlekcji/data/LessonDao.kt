package pl.planlekcji.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class LessonDao {

    @Query("SELECT * FROM lessons WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay, startMinute, number")
    abstract fun observeRange(fromDay: Long, toDay: Long): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay, startMinute, number")
    abstract suspend fun getRange(fromDay: Long, toDay: Long): List<LessonEntity>

    @Query("SELECT COUNT(*) FROM lessons WHERE epochDay BETWEEN :fromDay AND :toDay")
    abstract suspend fun countRange(fromDay: Long, toDay: Long): Int

    /** Każda para przedmiot - sala z Librusa (sala null, gdy Librus jej nie podał). */
    @Query("SELECT DISTINCT subject, room FROM lessons ORDER BY subject")
    abstract fun observeSubjectRooms(): Flow<List<SubjectRoom>>

    @Query("DELETE FROM lessons WHERE epochDay BETWEEN :fromDay AND :toDay")
    abstract suspend fun deleteRange(fromDay: Long, toDay: Long)

    @Query("DELETE FROM lessons")
    abstract suspend fun deleteAll()

    @Insert
    abstract suspend fun insertAll(lessons: List<LessonEntity>)

    /** Podmienia cały zakres dni naraz — np. po pobraniu tygodnia z Librusa. */
    @Transaction
    open suspend fun replaceRange(fromDay: Long, toDay: Long, lessons: List<LessonEntity>) {
        deleteRange(fromDay, toDay)
        insertAll(lessons)
    }
}

/** Wynik [LessonDao.observeSubjectRooms]. */
data class SubjectRoom(val subject: String, val room: String?)
