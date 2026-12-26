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
import pl.planlekcji.data.GradeRepository
import pl.planlekcji.domain.Grade
import pl.planlekcji.domain.GradeStats
import pl.planlekcji.domain.OverallAverage
import pl.planlekcji.domain.SubjectGrades
import pl.planlekcji.librus.LibrusSync
import pl.planlekcji.librus.SyncStatus

/** Okres ocen: semestr 1, semestr 2 albo cały rok (null). */
data class GradesUiState(
    /** null oznacza, że jeszcze nie wczytano z bazy. */
    val grades: List<Grade>? = null,
    val semester: Int? = 1,
    val subjects: List<SubjectGrades> = emptyList(),
    val overall: OverallAverage? = null,
    val recent: List<Grade> = emptyList(),
    val status: SyncStatus = SyncStatus(),
) {
    val hasSecondSemester: Boolean get() = grades.orEmpty().any { it.semester == 2 }
}

class GradesViewModel(
    grades: GradeRepository,
    private val librus: LibrusSync,
    private val status: StateFlow<SyncStatus>,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /** Liczba 0 oznacza bieżący semestr (wybierany automatycznie), -1 cały rok. */
    private val semester = MutableStateFlow(0)

    val uiState: StateFlow<GradesUiState> =
        combine(grades.observe(), semester, status) { all, chosen, syncStatus ->
            val effective = when (chosen) {
                0 -> GradeStats.defaultSemester(all)
                -1 -> null
                else -> chosen
            }
            val subjects = GradeStats.bySubject(all, effective)
            GradesUiState(
                grades = all,
                semester = effective,
                subjects = subjects,
                overall = GradeStats.overall(subjects, effective),
                recent = GradeStats.recent(all.filter { effective == null || it.semester == effective }, RECENT_COUNT),
                status = syncStatus,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GradesUiState(status = status.value))

    fun setSemester(value: Int?) {
        semester.value = value ?: -1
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

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as PlanLekcjiApp
                GradesViewModel(app.grades, app.librusSync, app.syncStatus.status, app.appScope)
            }
        }
    }
}
