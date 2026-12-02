package pl.planlekcji.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [LessonEntity::class, AttendanceEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun lessonDao(): LessonDao
    abstract fun attendanceDao(): AttendanceDao

    companion object {
        /** 0.7.0: frekwencja. Plan lekcji zostaje, więc widgety działają od razu po aktualizacji. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(AttendanceEntity.CREATE_SQL)
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "plan-lekcji.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
