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
import pl.planlekcji.data.EventRepository
import pl.planlekcji.data.ScheduleRepository
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LuckyNumber
import pl.planlekcji.domain.NextDay
import pl.planlekcji.domain.NextDaySummary
import pl.planlekcji.domain.SchoolEvent
import pl.planlekcji.domain.SchoolEvents
import pl.planlekcji.domain.ScheduleCalculator
import pl.planlekcji.domain.ScheduleState
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

enum class ViewMode { DAY, WEEK }

data class TodayUiState(
    val now: LocalDateTime,
    val selectedDate: LocalDate,
    val mode: ViewMode = ViewMode.DAY,
    val lessonsOfSelectedDay: List<Lesson> = emptyList(),
    val lessonsOfSelectedWeek: List<Lesson> = emptyList(),
    val state: ScheduleState? = null,
    /** Wpisy terminarza od dziś (sprawdziany i kartkówki oznaczone w planie dnia). */
    val events: List<SchoolEvent> = emptyList(),
    /** Karta „Jutro” po ostatniej lekcji dzisiaj. */
    val nextDay: NextDaySummary? = null,
    /** Najbliższy sprawdzian lub kartkówka (linia pod kartą „Teraz”). */
    val nextTest: SchoolEvent? = null,
) {
    val isToday: Boolean get() = selectedDate == now.toLocalDate()
    val weekStart: LocalDate get() = mondayOf(selectedDate)
    val isCurrentWeek: Boolean get() = weekStart == mondayOf(now.toLocalDate())
}

fun mondayOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val repository: ScheduleRepository,
    private val eventRepository: EventRepository,
    private val luckyNumber: StateFlow<LuckyNumber?>,
    private val clock: Clock,
) : ViewModel() {

    private val selectedDate = MutableStateFlow(LocalDate.now(clock))
    private val mode = MutableStateFlow(ViewMode.DAY)

    /** Tyka równo z pełną sekundą — tylko gdy ekran jest widoczny (WhileSubscribed). */
    private val ticker: Flow<LocalDateTime> = flow {
        while (true) {
            val now = LocalDateTime.now(clock)
            emit(now)
            delay(1000L - now.nano / 1_000_000)
        }
    }

    /**
     * Lekcje od dziś (albo od początku wybranego tygodnia) do dwóch tygodni naprzód —
     * tyle wystarczy, by znaleźć „następną” i narysować wybrany tydzień.
     */
    private val lessons: Flow<List<Lesson>> =
        combine(ticker.map { it.toLocalDate() }.distinctUntilChanged(), selectedDate) { today, selected ->
            val weekStart = mondayOf(selected)
            minOf(today, weekStart) to maxOf(today.plusDays(14), weekStart.plusDays(6))
        }
            .distinctUntilChanged()
            .flatMapLatest { (from, to) -> repository.observeLessons(from, to) }

    /** Terminarz od początku wybranego tygodnia (albo od dziś), zmienia się razem z wybranym dniem. */
    private val events: Flow<List<SchoolEvent>> =
        combine(ticker.map { it.toLocalDate() }.distinctUntilChanged(), selectedDate) { today, selected -> minOf(today, mondayOf(selected)) }
            .distinctUntilChanged()
            .flatMapLatest { from -> eventRepository.observeFrom(from) }

    private val extras: Flow<Pair<List<SchoolEvent>, LuckyNumber?>> = combine(events, luckyNumber) { e, l -> e to l }

    val uiState: StateFlow<TodayUiState> =
        combine(ticker, selectedDate, mode, lessons, extras) { now, selected, currentMode, all, (schoolEvents, lucky) ->
            val weekStart = mondayOf(selected)
            val state = ScheduleCalculator.compute(all, now)
            TodayUiState(
                now = now,
                selectedDate = selected,
                mode = currentMode,
                lessonsOfSelectedDay = all.filter { it.date == selected },
                lessonsOfSelectedWeek = all.filter { !it.date.isBefore(weekStart) && !it.date.isAfter(weekStart.plusDays(6)) },
                state = state,
                events = schoolEvents,
                nextDay = NextDay.of(state, all, schoolEvents, lucky),
                nextTest = SchoolEvents.nextTest(schoolEvents, all, now),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TodayUiState(LocalDateTime.now(clock), selectedDate.value),
        )

    /** Strzałki: o dzień w widoku dnia, o tydzień w widoku tygodnia. */
    fun previous() = selectedDate.update { if (mode.value == ViewMode.WEEK) it.minusWeeks(1) else it.minusDays(1) }
    fun next() = selectedDate.update { if (mode.value == ViewMode.WEEK) it.plusWeeks(1) else it.plusDays(1) }
    fun goToToday() = selectedDate.update { LocalDate.now(clock) }

    fun selectDay(date: LocalDate) {
        selectedDate.value = date
    }

    fun setMode(newMode: ViewMode) {
        mode.value = newMode
    }

    /** Dotknięcie dnia w widoku tygodnia otwiera ten dzień. */
    fun openDay(date: LocalDate) {
        selectedDate.value = date
        mode.value = ViewMode.DAY
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as PlanLekcjiApp
                TodayViewModel(app.repository, app.events, app.luckyNumbers.luckyNumber, Clock.systemDefaultZone())
            }
        }
    }
}
