package pl.planlekcji.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [LessonEntity::class, AttendanceEntity::class, GradeEntity::class, EventEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun lessonDao(): LessonDao
    abstract fun attendanceDao(): AttendanceDao
    abstract fun gradeDao(): GradeDao
    abstract fun eventDao(): EventDao

    companion object {
        /** 0.7.0: frekwencja. Plan lekcji zostaje, więc widgety działają od razu po aktualizacji. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(AttendanceEntity.CREATE_SQL)
        }

        /** 0.8.0: oceny i terminarz. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(GradeEntity.CREATE_SQL)
                db.execSQL(EventEntity.CREATE_SQL)
            }
        }

        /**
         * 0.8.3: poprawy ocen („[1 4]”). Pobrane oceny uzupełnią się przy najbliższej synchronizacji.
         * Przy aktualizacji z 0.7.x (baza 2) MIGRATION_2_3 tworzy `grades` z aktualnego CREATE_SQL,
         * który ma już `improvedById`, więc kolumnę dodajemy tylko wtedy, gdy jej brakuje.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!db.hasColumn("grades", "improvedById")) db.execSQL(GradeEntity.ADD_IMPROVED_BY_SQL)
            }
        }

        private fun SupportSQLiteDatabase.hasColumn(table: String, column: String): Boolean =
            query("PRAGMA table_info(`$table`)").use { c ->
                val nameIdx = c.getColumnIndexOrThrow("name")
                generateSequence { if (c.moveToNext()) c.getString(nameIdx) else null }.any { it == column }
            }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "plan-lekcji.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
