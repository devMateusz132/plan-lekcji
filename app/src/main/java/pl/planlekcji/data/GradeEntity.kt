package pl.planlekcji.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pl.planlekcji.domain.Grade
import pl.planlekcji.domain.GradeKind
import pl.planlekcji.domain.GradeStats
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@Entity(tableName = "grades")
data class GradeEntity(
    @PrimaryKey val id: String,
    val subject: String,
    val value: String,
    val category: String,
    val weight: Int?,
    val countsToAverage: Boolean,
    val kind: String,
    val semester: Int,
    val epochDay: Long,
    val addedAtMillis: Long?,
    val teacher: String?,
    val comment: String?,
    val improvedById: String?,
) {
    fun toDomain() = Grade(
        id = id,
        subject = subject,
        value = value,
        category = category,
        weight = weight,
        countsToAverage = countsToAverage,
        kind = runCatching { GradeKind.valueOf(kind) }.getOrDefault(GradeKind.NORMAL),
        semester = semester,
        date = LocalDate.ofEpochDay(epochDay),
        addedAt = addedAtMillis?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) },
        teacher = teacher,
        comment = comment,
        improvedById = improvedById,
    )

    companion object {
        fun from(grade: Grade) = GradeEntity(
            id = grade.id,
            subject = grade.subject,
            value = grade.value,
            category = grade.category,
            weight = grade.weight,
            countsToAverage = grade.countsToAverage,
            kind = grade.kind.name,
            semester = grade.semester,
            epochDay = grade.date.toEpochDay(),
            addedAtMillis = grade.addedAt?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
            teacher = grade.teacher,
            comment = grade.comment,
            improvedById = grade.improvedById,
        )

        /**
         * Tabela dodana w wersji 3 bazy (0.8.0), musi zgadzać się z polami encji.
         * Uwaga: ma już kolumny z późniejszych wersji bazy, więc każda migracja, która dodaje
         * kolumnę do `grades`, musi najpierw sprawdzić, czy jej nie ma (patrz MIGRATION_3_4).
         */
        const val CREATE_SQL = "CREATE TABLE IF NOT EXISTS `grades` (" +
            "`id` TEXT NOT NULL, `subject` TEXT NOT NULL, `value` TEXT NOT NULL, `category` TEXT NOT NULL, " +
            "`weight` INTEGER, `countsToAverage` INTEGER NOT NULL, `kind` TEXT NOT NULL, `semester` INTEGER NOT NULL, " +
            "`epochDay` INTEGER NOT NULL, `addedAtMillis` INTEGER, `teacher` TEXT, `comment` TEXT, `improvedById` TEXT, " +
            "PRIMARY KEY(`id`))"

        /** 0.8.3: poprawy ocen. */
        const val ADD_IMPROVED_BY_SQL = "ALTER TABLE `grades` ADD COLUMN `improvedById` TEXT"
    }
}

@Dao
abstract class GradeDao {
    @Query("SELECT * FROM grades ORDER BY epochDay DESC")
    abstract fun observeAll(): Flow<List<GradeEntity>>

    @Query("SELECT id FROM grades")
    abstract suspend fun ids(): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM grades WHERE category != '')")
    abstract suspend fun hasCategories(): Boolean

    @Query("DELETE FROM grades")
    abstract suspend fun deleteAll()

    @Insert
    abstract suspend fun insertAll(grades: List<GradeEntity>)

    /** Librus zwraca zawsze cały rok, więc podmieniamy wszystko naraz. */
    @Transaction
    open suspend fun replaceAll(grades: List<GradeEntity>) {
        deleteAll()
        insertAll(grades)
    }
}

class GradeRepository(private val dao: GradeDao) {
    // Pary poprawy ustawiane przy każdym odczycie, więc działa to też na ocenach zapisanych wcześniej.
    fun observe(): Flow<List<Grade>> =
        dao.observeAll().map { rows -> GradeStats.orientImprovements(rows.map(GradeEntity::toDomain)) }

    suspend fun ids(): Set<String> = dao.ids().toSet()

    /** Czy zapisane oceny mają kategorie, czyli czy Librus udostępnia je w tej szkole. */
    suspend fun hasCategories(): Boolean = dao.hasCategories()

    suspend fun replace(grades: List<Grade>) = dao.replaceAll(grades.distinctBy { it.id }.map(GradeEntity::from))

    suspend fun clear() = dao.deleteAll()
}
