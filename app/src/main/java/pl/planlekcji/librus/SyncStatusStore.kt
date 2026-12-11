package pl.planlekcji.librus

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SyncStatus(
    val lastSuccessAtMillis: Long? = null,
    val error: LibrusErrorKind? = null,
    val running: Boolean = false,
    /** Frekwencja pobierana jest rzadziej niż plan i ma własny stan. */
    val attendanceAtMillis: Long? = null,
    val attendanceError: LibrusErrorKind? = null,
    /** Oceny i terminarz też mają własny stan (szkoła może je ukrywać). */
    val gradesAtMillis: Long? = null,
    val gradesError: LibrusErrorKind? = null,
    val eventsAtMillis: Long? = null,
)

/** Stan ostatniej synchronizacji — do pokazania w aplikacji („zsynchronizowano 7:12”, błąd). */
class SyncStatusStore(context: Context) {
    private val prefs = context.getSharedPreferences("librus_sync", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        SyncStatus(
            lastSuccessAtMillis = prefs.getLong(KEY_SUCCESS, 0L).takeIf { it > 0 },
            error = prefs.getString(KEY_ERROR, null)?.let(::kindOf),
            attendanceAtMillis = prefs.getLong(KEY_ATTENDANCE, 0L).takeIf { it > 0 },
            attendanceError = prefs.getString(KEY_ATTENDANCE_ERROR, null)?.let(::kindOf),
            gradesAtMillis = prefs.getLong(KEY_GRADES, 0L).takeIf { it > 0 },
            gradesError = prefs.getString(KEY_GRADES_ERROR, null)?.let(::kindOf),
            eventsAtMillis = prefs.getLong(KEY_EVENTS, 0L).takeIf { it > 0 },
        ),
    )
    val status: StateFlow<SyncStatus> = state.asStateFlow()

    fun started() = state.update { it.copy(running = true) }

    fun succeeded(atMillis: Long) {
        prefs.edit().putLong(KEY_SUCCESS, atMillis).remove(KEY_ERROR).apply()
        state.update { it.copy(lastSuccessAtMillis = atMillis, error = null, running = false) }
    }

    fun attendanceSucceeded(atMillis: Long) {
        prefs.edit().putLong(KEY_ATTENDANCE, atMillis).remove(KEY_ATTENDANCE_ERROR).apply()
        state.update { it.copy(attendanceAtMillis = atMillis, attendanceError = null) }
    }

    fun attendanceFailed(kind: LibrusErrorKind) {
        prefs.edit().putString(KEY_ATTENDANCE_ERROR, kind.name).apply()
        state.update { it.copy(attendanceError = kind) }
    }

    fun gradesSucceeded(atMillis: Long) {
        prefs.edit().putLong(KEY_GRADES, atMillis).remove(KEY_GRADES_ERROR).apply()
        state.update { it.copy(gradesAtMillis = atMillis, gradesError = null) }
    }

    fun gradesFailed(kind: LibrusErrorKind) {
        prefs.edit().putString(KEY_GRADES_ERROR, kind.name).apply()
        state.update { it.copy(gradesError = kind) }
    }

    fun eventsSucceeded(atMillis: Long) {
        prefs.edit().putLong(KEY_EVENTS, atMillis).apply()
        state.update { it.copy(eventsAtMillis = atMillis) }
    }

    /** Koniec synchronizacji bez zmiany jej wyniku (np. szybkie sprawdzenie przerwane brakiem sieci). */
    fun stopped() = state.update { it.copy(running = false) }

    fun failed(kind: LibrusErrorKind) {
        prefs.edit().putString(KEY_ERROR, kind.name).apply()
        state.update { it.copy(error = kind, running = false) }
    }

    fun clear() {
        prefs.edit().clear().apply()
        state.value = SyncStatus()
    }

    private companion object {
        const val KEY_SUCCESS = "last_success"
        const val KEY_ERROR = "last_error"
        const val KEY_ATTENDANCE = "attendance_success"
        const val KEY_ATTENDANCE_ERROR = "attendance_error"
        const val KEY_GRADES = "grades_success"
        const val KEY_GRADES_ERROR = "grades_error"
        const val KEY_EVENTS = "events_success"

        fun kindOf(name: String) = runCatching { LibrusErrorKind.valueOf(name) }.getOrNull()
    }
}
