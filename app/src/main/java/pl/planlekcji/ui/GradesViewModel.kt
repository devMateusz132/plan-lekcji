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
import pl.planlekcji.data.EventRepository
import pl.planlekcji.data.GradeRepository
import pl.planlekcji.domain.Grade
import pl.planlekcji.domain.GradeStats
import pl.planlekcji.domain.SchoolEvent
import pl.planlekcji.domain.SchoolEvents
import pl.planlekcji.domain.SubjectGrades
import pl.planlekcji.librus.LibrusSync
import pl.planlekcji.librus.SyncStatus
import java.time.LocalDate

/** Co pokazać w zakładce „Oceny”: oceny albo terminarz (sprawdziany, kartkówki). */
enum class GradesView { GRADES, EVENTS }

/** Okres ocen: semestr 1, semestr 2 albo cały rok (null). */
data class GradesUiState(
    /** null oznacza, że jeszcze nie wczytano z bazy. */
    val grades: List<Grade>? = null,
    val semester: Int? = 1,
    val view: GradesView = GradesView.GRADES,
    val subjects: List<SubjectGrades> = emptyList(),
    val overall: Double? = null,
    val recent: List<Grade> = emptyList(),
    val events: List<SchoolEvent> = emptyList(),
    val status: SyncStatus = SyncStatus(),
) {
    val hasSecondSemester: Boolean get() = grades.orEmpty().any { it.semester == 2 }
}

class GradesViewModel(
    grades: GradeRepository,
    events: EventRepository,
    private val librus: LibrusSync,
    private val status: StateFlow<SyncStatus>,
    private val appScope: CoroutineScope,
    initialView: GradesView,
) : ViewModel() {

    /** Liczba 0 oznacza bieżący semestr (wybierany automatycznie), -1 cały rok. */
    private val semester = MutableStateFlow(0)
    private val view = MutableStateFlow(initialView)

    val uiState: StateFlow<GradesUiState> =
        combine(grades.observe(), events.observeFrom(LocalDate.now()), semester, view, status) { all, upcoming, chosen, currentView, syncStatus ->
            val effective = when (chosen) {
                0 -> GradeStats.defaultSemester(all)
                -1 -> null
                else -> chosen
            }
            val subjects = GradeStats.bySubject(all, effective)
            GradesUiState(
                grades = all,
                semester = effective,
                view = currentView,
                subjects = subjects,
                overall = GradeStats.overall(subjects),
                recent = GradeStats.recent(all.filter { effective == null || it.semester == effective }, RECENT_COUNT),
                events = SchoolEvents.upcoming(upcoming, LocalDate.now()),
                status = syncStatus,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GradesUiState(view = initialView, status = status.value))

    fun setSemester(value: Int?) {
        semester.value = value ?: -1
    }

    fun setView(value: GradesView) {
        view.value = value
    }

    /** Przycisk „odśwież” i przeciągnięcie w dół. */
    fun refresh() {
        appScope.launch { librus.sync(forceExtras = true) }
    }

    /** Wejście do zakładki: odświeża oceny, jeśli ostatnio pobrane dawniej niż kwadrans temu. */
    fun refreshIfStale() {
        val current = status.value
        if (current.running) return
        val last = current.gradesAtMillis ?: 0L
        if (System.currentTimeMillis() - last > STALE_AFTER_MILLIS) refresh()
    }

    companion object {
        private const val STALE_AFTER_MILLIS = 15 * 60 * 1000L
        private const val RECENT_COUNT = 5

        fun factory(initialView: GradesView): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as PlanLekcjiApp
                GradesViewModel(app.grades, app.events, app.librusSync, app.syncStatus.status, app.appScope, initialView)
            }
        }
    }
}
