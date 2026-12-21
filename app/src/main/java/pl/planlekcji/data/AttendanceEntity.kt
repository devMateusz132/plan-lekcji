package pl.planlekcji.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pl.planlekcji.domain.AttendanceEntry
import pl.planlekcji.domain.AttendanceKind
import java.time.LocalDate

@Entity(tableName = "attendance")
data class AttendanceEntity(
    @PrimaryKey val id: String,
    val epochDay: Long,
    val lessonNo: Int,
    val subject: String,
    val kind: String,
    val short: String,
    val typeName: String,
    val semester: Int,
) {
    fun toDomain() = AttendanceEntry(
        id = id,
        date = LocalDate.ofEpochDay(epochDay),
        lessonNo = lessonNo,
        subject = subject,
        kind = runCatching { AttendanceKind.valueOf(kind) }.getOrDefault(AttendanceKind.PRESENT),
        short = short,
        typeName = typeName,
        semester = semester,
    )

    companion object {
        fun from(entry: AttendanceEntry) = AttendanceEntity(
            id = entry.id,
            epochDay = entry.date.toEpochDay(),
            lessonNo = entry.lessonNo,
            subject = entry.subject,
            kind = entry.kind.name,
            short = entry.short,
            typeName = entry.typeName,
            semester = entry.semester,
        )

        /** Tabela dodana w wersji 2 bazy (0.7.0) — musi zgadzać się z polami encji. */
        const val CREATE_SQL = "CREATE TABLE IF NOT EXISTS `attendance` (" +
            "`id` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, `lessonNo` INTEGER NOT NULL, " +
            "`subject` TEXT NOT NULL, `kind` TEXT NOT NULL, `short` TEXT NOT NULL, " +
            "`typeName` TEXT NOT NULL, `semester` INTEGER NOT NULL, PRIMARY KEY(`id`))"
    }
}

@Dao
abstract class AttendanceDao {
    @Query("SELECT * FROM attendance ORDER BY epochDay DESC, lessonNo")
    abstract fun observeAll(): Flow<List<AttendanceEntity>>

    @Query("DELETE FROM attendance")
    abstract suspend fun deleteAll()

    @Insert
    abstract suspend fun insertAll(entries: List<AttendanceEntity>)

    /** Librus zwraca zawsze cały rok — podmieniamy wszystko naraz. */
    @Transaction
    open suspend fun replaceAll(entries: List<AttendanceEntity>) {
        deleteAll()
        insertAll(entries)
    }
}

class AttendanceRepository(private val dao: AttendanceDao) {
    fun observe(): Flow<List<AttendanceEntry>> = dao.observeAll().map { rows -> rows.map(AttendanceEntity::toDomain) }

    suspend fun all(): List<AttendanceEntry> = observe().first()

    suspend fun replace(entries: List<AttendanceEntry>) =
        dao.replaceAll(entries.distinctBy { it.id }.map(AttendanceEntity::from))

    suspend fun clear() = dao.deleteAll()
}
