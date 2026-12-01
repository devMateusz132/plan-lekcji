package pl.planlekcji.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.data.ScheduleRepository
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.ScheduleCalculator
import pl.planlekcji.domain.ScheduleState
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

data class TodayUiState(
    val now: LocalDateTime,
    val selectedDate: LocalDate,
    val lessonsOfSelectedDay: List<Lesson> = emptyList(),
    val state: ScheduleState? = null,
) {
    val isToday: Boolean get() = selectedDate == now.toLocalDate()
}

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val repository: ScheduleRepository,
    private val clock: Clock,
) : ViewModel() {

    private val selectedDate = MutableStateFlow(LocalDate.now(clock))

    /** Tyka równo z pełną sekundą — tylko gdy ekran jest widoczny (WhileSubscribed). */
    private val ticker: Flow<LocalDateTime> = flow {
        while (true) {
            val now = LocalDateTime.now(clock)
            emit(now)
            delay(1000L - now.nano / 1_000_000)
        }
    }

    /** Lekcje od wybranego dnia (lub dziś) do dwóch tygodni naprzód — tyle wystarczy, by znaleźć „następną”. */
    private val lessons: Flow<List<Lesson>> =
        combine(ticker.map { it.toLocalDate() }.distinctUntilChanged(), selectedDate) { today, selected ->
            minOf(today, selected) to maxOf(today.plusDays(14), selected)
        }
            .distinctUntilChanged()
            .flatMapLatest { (from, to) -> repository.observeLessons(from, to) }

    val uiState: StateFlow<TodayUiState> =
        combine(ticker, selectedDate, lessons) { now, selected, all ->
            TodayUiState(
                now = now,
                selectedDate = selected,
                lessonsOfSelectedDay = all.filter { it.date == selected },
                state = ScheduleCalculator.compute(all, now),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TodayUiState(LocalDateTime.now(clock), selectedDate.value),
        )

    fun previousDay() = selectedDate.update { it.minusDays(1) }
    fun nextDay() = selectedDate.update { it.plusDays(1) }
    fun goToToday() = selectedDate.update { LocalDate.now(clock) }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as PlanLekcjiApp
                TodayViewModel(app.repository, Clock.systemDefaultZone())
            }
        }
    }
}
