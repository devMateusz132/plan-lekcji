package pl.planlekcji

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.planlekcji.data.AppDatabase
import pl.planlekcji.data.ScheduleRepository
import pl.planlekcji.widget.WidgetRefresher
import java.time.LocalDate

/** Prosty „kontener zależności” — wystarczy dla jednej aplikacji, bez Hilta. */
class PlanLekcjiApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val repository: ScheduleRepository by lazy { ScheduleRepository(database.lessonDao()) }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            // Tymczasowo, do czasu logowania do Librusa.
            if (repository.ensureSampleData(LocalDate.now())) {
                WidgetRefresher.refresh(this@PlanLekcjiApp)
            }
        }
    }
}
