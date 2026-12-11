package pl.planlekcji.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pl.planlekcji.domain.SchoolEvent
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey val id: String,
    val epochDay: Long,
    val lessonNo: Int?,
    val subject: String?,
    val category: String,
    val content: String,
    val addedAtMillis: Long?,
) {
    fun toDomain() = SchoolEvent(
        id = id,
        date = LocalDate.ofEpochDay(epochDay),
        lessonNo = lessonNo,
        subject = subject,
        category = category,
        content = content,
        addedAt = addedAtMillis?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) },
    )

    companion object {
        fun from(event: SchoolEvent) = EventEntity(
            id = event.id,
            epochDay = event.date.toEpochDay(),
            lessonNo = event.lessonNo,
            subject = event.subject,
            category = event.category,
            content = event.content,
            addedAtMillis = event.addedAt?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
        )

        /** Tabela dodana w wersji 3 bazy (0.8.0), musi zgadzać się z polami encji. */
        const val CREATE_SQL = "CREATE TABLE IF NOT EXISTS `events` (" +
            "`id` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, `lessonNo` INTEGER, `subject` TEXT, " +
            "`category` TEXT NOT NULL, `content` TEXT NOT NULL, `addedAtMillis` INTEGER, PRIMARY KEY(`id`))"
    }
}

@Dao
abstract class EventDao {
    @Query("SELECT * FROM events WHERE epochDay >= :fromDay ORDER BY epochDay, lessonNo")
    abstract fun observeFrom(fromDay: Long): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE epochDay >= :fromDay ORDER BY epochDay, lessonNo")
    abstract suspend fun getFrom(fromDay: Long): List<EventEntity>

    @Query("SELECT id FROM events")
    abstract suspend fun ids(): List<String>

    @Query("DELETE FROM events")
    abstract suspend fun deleteAll()

    @Insert
    abstract suspend fun insertAll(events: List<EventEntity>)

    @Transaction
    open suspend fun replaceAll(events: List<EventEntity>) {
        deleteAll()
        insertAll(events)
    }
}

class EventRepository(private val dao: EventDao) {
    fun observeFrom(from: LocalDate): Flow<List<SchoolEvent>> =
        dao.observeFrom(from.toEpochDay()).map { rows -> rows.map(EventEntity::toDomain) }

    suspend fun getFrom(from: LocalDate): List<SchoolEvent> = dao.getFrom(from.toEpochDay()).map(EventEntity::toDomain)

    suspend fun ids(): Set<String> = dao.ids().toSet()

    suspend fun replace(events: List<SchoolEvent>) = dao.replaceAll(events.distinctBy { it.id }.map(EventEntity::from))

    suspend fun clear() = dao.deleteAll()
}
