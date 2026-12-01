package pl.planlekcji.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LessonStatus
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "lessons", indices = [Index("epochDay")])
data class LessonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val number: Int,
    /** Minuty od północy, np. 8:00 → 480. */
    val startMinute: Int,
    val endMinute: Int,
    val subject: String,
    val room: String?,
    val teacher: String?,
    val status: String,
) {
    fun toDomain() = Lesson(
        date = LocalDate.ofEpochDay(epochDay),
        number = number,
        start = LocalTime.ofSecondOfDay(startMinute * 60L),
        end = LocalTime.ofSecondOfDay(endMinute * 60L),
        subject = subject,
        room = room,
        teacher = teacher,
        status = runCatching { LessonStatus.valueOf(status) }.getOrDefault(LessonStatus.NORMAL),
    )

    companion object {
        fun from(lesson: Lesson) = LessonEntity(
            epochDay = lesson.date.toEpochDay(),
            number = lesson.number,
            startMinute = lesson.start.toSecondOfDay() / 60,
            endMinute = lesson.end.toSecondOfDay() / 60,
            subject = lesson.subject,
            room = lesson.room,
            teacher = lesson.teacher,
            status = lesson.status.name,
        )
    }
}
