package pl.planlekcji.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.data.EventRepository
import pl.planlekcji.domain.SchoolEvent
import pl.planlekcji.domain.SchoolEvents
import pl.planlekcji.librus.LibrusSync
import pl.planlekcji.librus.SyncStatus
import java.time.LocalDate

data class EventsUiState(
    /** Wpisy od dziś; null oznacza, że jeszcze nie wczytano z bazy. */
    val events: List<SchoolEvent>? = null,
    val status: SyncStatus = SyncStatus(),
)

class EventsViewModel(
    events: EventRepository,
    private val librus: LibrusSync,
    private val status: StateFlow<SyncStatus>,
    private val appScope: CoroutineScope,
) : ViewModel() {

    val uiState: StateFlow<EventsUiState> =
        combine(events.observeFrom(LocalDate.now()), status) { upcoming, syncStatus ->
            EventsUiState(SchoolEvents.upcoming(upcoming, LocalDate.now()), syncStatus)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EventsUiState(status = status.value))

    /** Przycisk „odśwież” i przeciągnięcie w dół. */
    fun refresh() {
        appScope.launch { librus.sync(forceExtras = true) }
    }

    /** Wejście do zakładki: odświeża terminarz, jeśli ostatnio pobrany dawniej niż kwadrans temu. */
    fun refreshIfStale() {
        val current = status.value
        if (current.running) return
        val last = current.eventsAtMillis ?: 0L
        if (System.currentTimeMillis() - last > STALE_AFTER_MILLIS) refresh()
    }

    companion object {
        private const val STALE_AFTER_MILLIS = 15 * 60 * 1000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as PlanLekcjiApp
                EventsViewModel(app.events, app.librusSync, app.syncStatus.status, app.appScope)
            }
        }
    }
}
