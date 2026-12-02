package pl.planlekcji.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.data.AttendanceRepository
import pl.planlekcji.domain.AttendanceEntry
import pl.planlekcji.domain.AttendancePeriod
import pl.planlekcji.domain.AttendanceStats
import pl.planlekcji.domain.AttendanceSummary
import pl.planlekcji.librus.LibrusSync
import pl.planlekcji.librus.SyncStatus

/** Co pokazać w zakładce: listę przedmiotów albo nieobecności dzień po dniu. */
enum class AttendanceView { SUBJECTS, DAYS }

data class AttendanceUiState(
    /** null — jeszcze nie wczytano z bazy. */
    val entries: List<AttendanceEntry>? = null,
    val period: AttendancePeriod = AttendancePeriod.SEMESTER_1,
    val view: AttendanceView = AttendanceView.SUBJECTS,
    val onlyUnexcused: Boolean = false,
    val summary: AttendanceSummary? = null,
    val status: SyncStatus = SyncStatus(),
) {
    val hasSecondSemester: Boolean get() = entries.orEmpty().any { it.semester == 2 }
}

class AttendanceViewModel(
    repository: AttendanceRepository,
    private val librus: LibrusSync,
    private val status: StateFlow<SyncStatus>,
    /** Synchronizacja nie może zginąć razem z ekranem — działa w zasięgu aplikacji. */
    private val appScope: CoroutineScope,
) : ViewModel() {

    private val period = MutableStateFlow<AttendancePeriod?>(null) // null = bieżący semestr
    private val view = MutableStateFlow(AttendanceView.SUBJECTS)
    private val onlyUnexcused = MutableStateFlow(false)
    private val options = combine(period, view, onlyUnexcused) { p, v, u -> Triple(p, v, u) }

    val uiState: StateFlow<AttendanceUiState> =
        combine(repository.observe(), options, status) { entries, (chosen, currentView, unexcused), syncStatus ->
            val effective = chosen ?: AttendanceStats.defaultPeriod(entries)
            AttendanceUiState(
                entries = entries,
                period = effective,
                view = currentView,
                onlyUnexcused = unexcused,
                summary = AttendanceStats.summarize(entries, effective),
                status = syncStatus,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AttendanceUiState(status = status.value))

    fun setPeriod(value: AttendancePeriod) {
        period.value = value
    }

    fun setView(value: AttendanceView) {
        view.value = value
    }

    fun setOnlyUnexcused(value: Boolean) {
        onlyUnexcused.value = value
    }

    /** Przycisk „odśwież”. */
    fun refresh() {
        appScope.launch { librus.sync(forceAttendance = true) }
    }

    /** Wejście do zakładki: odświeża frekwencję, jeśli ostatnio pobrana dawniej niż kwadrans temu. */
    fun refreshIfStale() {
        val current = status.value
        if (current.running) return
        val last = current.attendanceAtMillis ?: 0L
        if (System.currentTimeMillis() - last > STALE_AFTER_MILLIS) refresh()
    }

    companion object {
        private const val STALE_AFTER_MILLIS = 15 * 60 * 1000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as PlanLekcjiApp
                AttendanceViewModel(app.attendance, app.librusSync, app.syncStatus.status, app.appScope)
            }
        }
    }
}
