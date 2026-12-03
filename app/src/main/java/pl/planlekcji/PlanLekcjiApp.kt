package pl.planlekcji

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.planlekcji.data.AppDatabase
import pl.planlekcji.data.AttendanceRepository
import pl.planlekcji.data.RoomAssignmentStore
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
    val roomAssignments: RoomAssignmentStore by lazy { RoomAssignmentStore(this) }
    val repository: ScheduleRepository by lazy { ScheduleRepository(database.lessonDao(), roomAssignments) }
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
        LibrusSync(this, client, sessionStore, syncStatus, repository, settings, credentialStore, attendance)
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        appScope.launch {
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
