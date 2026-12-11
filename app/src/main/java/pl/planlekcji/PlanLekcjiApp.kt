package pl.planlekcji

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.planlekcji.data.AppDatabase
import pl.planlekcji.data.AttendanceRepository
import pl.planlekcji.data.EventRepository
import pl.planlekcji.data.GradeRepository
import pl.planlekcji.data.LuckyNumberStore
import pl.planlekcji.data.RoomPresetDownloader
import pl.planlekcji.data.RoomPresetStore
import pl.planlekcji.data.ScheduleRepository
import pl.planlekcji.librus.CredentialStore
import pl.planlekcji.librus.LibrusClient
import pl.planlekcji.librus.LibrusSync
import pl.planlekcji.librus.SessionStore
import pl.planlekcji.librus.SyncStatusStore
import pl.planlekcji.notify.Notifications
import pl.planlekcji.notify.SettingsStore
import pl.planlekcji.sync.SyncScheduler
import pl.planlekcji.update.AppUpdater
import pl.planlekcji.widget.WidgetRefresher

/** Prosty „kontener zależności” — wystarczy dla jednej aplikacji, bez Hilta. */
class PlanLekcjiApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val roomPresets: RoomPresetStore by lazy { RoomPresetStore(this) }
    val repository: ScheduleRepository by lazy { ScheduleRepository(database.lessonDao(), roomPresets) }
    val attendance: AttendanceRepository by lazy { AttendanceRepository(database.attendanceDao()) }
    val sessionStore: SessionStore by lazy { SessionStore(this) }
    val credentialStore: CredentialStore by lazy { CredentialStore(this) }
    val syncStatus: SyncStatusStore by lazy { SyncStatusStore(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val updater: AppUpdater by lazy { AppUpdater(this) }
    val librusSync: LibrusSync by lazy {
        // Kroki logowania i synchronizacji trafiają do logu systemowego (tag „Librus”): tylko adresy,
        // kody odpowiedzi i nazwy pól — nigdy login, hasło, tokeny ani ciasteczka.
        val client = LibrusClient(log = { Log.i("Librus", it) })
        val presetDownloader = RoomPresetDownloader(log = { Log.i("Librus", it) })
        LibrusSync(
            this, client, sessionStore, syncStatus, repository, settings, credentialStore, attendance,
            roomPresets, presetDownloader, luckyNumbers, grades, events,
        )
    }
    val luckyNumbers: LuckyNumberStore by lazy { LuckyNumberStore(this) }
    val grades: GradeRepository by lazy { GradeRepository(database.gradeDao()) }
    val events: EventRepository by lazy { EventRepository(database.eventDao()) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        appScope.launch {
            // Ręczne sale z wersji 0.7.3-0.7.4 zastąpiła rozpiska klasy.
            deleteSharedPreferences("room_assignments")
            deleteSharedPreferences("room_assignments_days")
            // Logowanie jest wymagane: bez konta Librus nie pokazujemy żadnego planu
            // (także przykładowego ze starszych wersji), widgety proszą o zalogowanie.
            if (sessionStore.session.value == null) {
                repository.clearAll()
                WidgetRefresher.refresh(this@PlanLekcjiApp)
            } else {
                SyncScheduler.migratePeriodic(this@PlanLekcjiApp)
            }
        }
    }
}
