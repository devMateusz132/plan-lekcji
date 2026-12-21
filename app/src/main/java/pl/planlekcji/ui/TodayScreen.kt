package pl.planlekcji.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.platform.LocalContext
import android.content.res.Configuration
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.domain.HolidayBreak
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.notify.Notifications
import pl.planlekcji.widget.BellAlarm
import pl.planlekcji.widget.WidgetRefresher
import java.time.LocalDate

/** Zakładka „Plan”: widok dnia albo tygodnia, wybierany przełącznikiem pod nagłówkiem. */
@Composable
fun TodayRoute(
    mode: ViewMode,
    contentPadding: PaddingValues,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onMode: (ViewMode) -> Unit,
    onOpenEvents: () -> Unit,
    viewModel: TodayViewModel = viewModel(factory = TodayViewModel.Factory),
) {
    LaunchedEffect(mode) { viewModel.setMode(mode) }
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val app = context.applicationContext as PlanLekcjiApp
    val session by app.sessionStore.session.collectAsStateWithLifecycle()
    val syncStatus by app.syncStatus.status.collectAsStateWithLifecycle()

    val luckyNumber by app.luckyNumbers.luckyNumber.collectAsStateWithLifecycle()
    val lucky = luckyNumber?.takeIf { session != null }?.label(ui.now.toLocalDate())
    val chip = when {
        session == null -> SyncChip(stringResource(R.string.chip_sample_plan), SyncChip.Tone.NEUTRAL)
        syncStatus.running -> SyncChip(stringResource(R.string.syncing), SyncChip.Tone.NEUTRAL)
        syncStatus.error != null -> SyncChip(stringResource(R.string.chip_sync_error), SyncChip.Tone.ERROR)
        else -> SyncChip(syncStatusText(syncStatus), SyncChip.Tone.OK, time = syncStatus.lastSuccessAtMillis?.let(::formatSyncTime))
    }.copy(lucky = lucky)

    // Powiadomienia o zmianach są domyślnie włączone — po zalogowaniu raz prosimy o zgodę.
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(session != null) {
        if (session != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !Notifications.canPost(context) &&
            !app.settings.permissionAsked
        ) {
            app.settings.permissionAsked = true
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Po każdym powrocie do aplikacji sprawdzamy, czy widget potrzebuje zgody na dokładne alarmy.
    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeCount++
        onPauseOrDispose { }
    }
    val needsExactAlarm by produceState(initialValue = false, resumeCount) {
        value = !BellAlarm.canScheduleExact(context) && WidgetRefresher.hasWidgets(context)
    }

    RefreshBox(
        running = syncStatus.running,
        // W zasięgu aplikacji: synchronizacja nie może zginąć razem z ekranem.
        onRefresh = { app.appScope.launch { app.librusSync.sync(forceExtras = true) } },
        contentPadding = contentPadding,
    ) {
        TodayScreen(
            ui = ui,
            contentPadding = contentPadding,
            chip = chip,
            onOpenAccount = onOpenAccount,
            onOpenSettings = onOpenSettings,
            showExactAlarmHint = needsExactAlarm,
            onGrantExactAlarm = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                    )
                }
            },
            onSelectDay = viewModel::selectDay,
            onOpenDay = { date ->
                viewModel.openDay(date)
                onMode(ViewMode.DAY)
            },
            onPrevious = viewModel::previous,
            onNext = viewModel::next,
            onToday = viewModel::goToToday,
            onOpenEvents = onOpenEvents,
            onMode = onMode,
        )
    }
}

@Composable
fun TodayScreen(
    ui: TodayUiState,
    contentPadding: PaddingValues,
    chip: SyncChip,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    showExactAlarmHint: Boolean,
    onGrantExactAlarm: () -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    onOpenEvents: () -> Unit,
    onMode: (ViewMode) -> Unit,
) {
    val current = (ui.state as? ScheduleState.InLesson)?.lesson
    val upcoming = when (val s = ui.state) {
        is ScheduleState.Break -> s.next
        is ScheduleState.BeforeSchool -> s.next
        else -> null
    }
    val week = ui.mode == ViewMode.WEEK
    val direction = LocalLayoutDirection.current

    // Przerwa świąteczna: życzenia zamiast planu dnia i tygodnia.
    val greeting = HolidayBreak.greeting(ui.now.toLocalDate())
    if (greeting != null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().snowScroll(),
            contentPadding = PaddingValues(
                start = contentPadding.calculateStartPadding(direction) + 16.dp,
                end = contentPadding.calculateEndPadding(direction) + 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val today = ui.now.toLocalDate()
            item { ScreenHeader(ui.copy(selectedDate = today, mode = ViewMode.DAY), chip.copy(lucky = null), onOpenAccount, onOpenSettings) }
            item { UpdateBanner() }
            item { HolidayCard(greeting, today) }
        }
        return
    }

    if (week && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        LandscapeWeek(ui, contentPadding, chip, current, onOpenAccount, onOpenSettings, onOpenDay, onPrevious, onNext, onToday, onMode)
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            // Przesunięcie palcem w bok: następny / poprzedni dzień (w widoku tygodnia — tydzień).
            .swipeNavigation(onPrevious, onNext)
            .snowScroll(),
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(direction) + 16.dp,
            end = contentPadding.calculateEndPadding(direction) + 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenHeader(ui, chip, onOpenAccount, onOpenSettings) }
        item { PlanModeSwitch(ui.mode, onMode, Modifier.fillMaxWidth()) }
        item { UpdateBanner() }
        if (showExactAlarmHint) item { ExactAlarmHint(onGrantExactAlarm) }

        if (week) {
            item { WeekHeader(ui, onPrevious, onNext, onToday) }
            item {
                if (ui.lessonsOfSelectedWeek.isEmpty()) {
                    EmptyText(stringResource(R.string.no_lessons_this_week))
                } else {
                    WeekGrid(
                        weekStart = ui.weekStart,
                        lessons = ui.lessonsOfSelectedWeek,
                        today = ui.now.toLocalDate(),
                        currentLesson = current,
                        onOpenDay = onOpenDay,
                    )
                }
            }
        } else {
            item { DayStrip(ui.weekStart, ui.selectedDate, ui.now.toLocalDate(), ui.lessonsOfSelectedWeek, onSelectDay) }
            item { NowCard(ui.state, ui.now) }
            // Najbliższy sprawdzian; gdy jest już na karcie „Jutro”, nie powtarzamy go.
            if (ui.isToday) {
                ui.nextTest?.takeIf { it !in ui.nextDay?.events.orEmpty() }?.let { test ->
                    item { NextTestLine(test, ui.now.toLocalDate(), onOpenEvents) }
                }
            }
            // Po ostatniej lekcji: co czeka jutro (zmiany, sprawdziany, numerek).
            if (ui.isToday) ui.nextDay?.let { summary -> item { NextDayCard(summary, ui.now.toLocalDate()) { onSelectDay(summary.date) } } }
            if (!ui.isToday) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${TimeFormat.dayName(ui.selectedDate.dayOfWeek)}, ${TimeFormat.dayAndMonth(ui.selectedDate)}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onToday) { Text(stringResource(R.string.back_to_today)) }
                    }
                }
            }
            item {
                AnimatedContent(
                    targetState = ui.selectedDate,
                    transitionSpec = {
                        val forward = targetState > initialState
                        (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                            (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
                    },
                    label = "day",
                ) { date ->
                    // Wychodzący dzień też ma swoje lekcje (z tego samego tygodnia), więc animacja nie miga pustką.
                    val lessons = ui.lessonsOfSelectedWeek.filter { it.date == date }
                    if (lessons.isEmpty()) {
                        EmptyText(stringResource(R.string.no_lessons_this_day))
                    } else {
                        DayTimeline(lessons, ui.now, current, upcoming, ui.events.filter { it.date == date })
                    }
                }
            }
        }
    }
}

private const val SWIPE_THRESHOLD = 120f

/** Przesunięcie palcem w bok: następny / poprzedni dzień albo tydzień. */
private fun Modifier.swipeNavigation(onPrevious: () -> Unit, onNext: () -> Unit): Modifier =
    pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                when {
                    total < -SWIPE_THRESHOLD -> onNext()
                    total > SWIPE_THRESHOLD -> onPrevious()
                }
            },
            onHorizontalDrag = { _, amount -> total += amount },
        )
    }

/**
 * Tydzień w poziomie: jeden wiersz nagłówka (strzałki, zakres dat, status) i tabela
 * na całą resztę ekranu, bez przewijania.
 */
@Composable
private fun LandscapeWeek(
    ui: TodayUiState,
    contentPadding: PaddingValues,
    chip: SyncChip,
    current: pl.planlekcji.domain.Lesson?,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    onMode: (ViewMode) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = contentPadding.calculateStartPadding(direction) + 8.dp,
                end = contentPadding.calculateEndPadding(direction) + 12.dp,
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 2.dp,
            )
            .swipeNavigation(onPrevious, onNext),
    ) {
        // Niski pasek nagłówka (40 dp) — każdy piksel wysokości idzie na tabelę.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(40.dp)) {
            PlanModeSwitch(ui.mode, onMode, Modifier.width(184.dp).height(36.dp))
            // Zakres dat skraca się pierwszy, gdy ekran jest wąski.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onPrevious) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.previous_week))
                }
                Text(
                    "${TimeFormat.dayAndMonth(ui.weekStart)} - ${TimeFormat.dayAndMonth(ui.weekStart.plusDays(6))}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                IconButton(onClick = onNext) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.next_week))
                }
                if (!ui.isCurrentWeek) {
                    TextButton(onClick = onToday) { Text(stringResource(R.string.today), maxLines = 1) }
                }
            }
            ChipButton(chip, onOpenAccount)
            SettingsIconButton(onOpenSettings)
        }
        if (ui.lessonsOfSelectedWeek.isEmpty()) {
            EmptyText(stringResource(R.string.no_lessons_this_week))
        } else {
            WeekGridLandscape(
                weekStart = ui.weekStart,
                lessons = ui.lessonsOfSelectedWeek,
                today = ui.now.toLocalDate(),
                currentLesson = current,
                onOpenDay = onOpenDay,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Status synchronizacji jako mały „chip” w nagłówku (dotknięcie otwiera konto Librus),
 * a po jego lewej szczęśliwy numerek ([lucky], np. „12” albo „jutro 12”).
 */
data class SyncChip(
    val text: String,
    val tone: Tone,
    val lucky: String? = null,
    /** Sama godzina synchronizacji, do niskiego paska w poziomie. */
    val time: String? = null,
) {
    enum class Tone { OK, NEUTRAL, ERROR }
}

@Composable
private fun ScreenHeader(ui: TodayUiState, chip: SyncChip, onOpenAccount: () -> Unit, onOpenSettings: () -> Unit) {
    val week = ui.mode == ViewMode.WEEK
    // U góry mała linia synchronizacji i zębatka, niżej duży dzień tygodnia, a pod nim data.
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            // Dotknięcie stanu synchronizacji otwiera konto Librus.
            Box(modifier = Modifier.weight(1f)) {
                Surface(onClick = onOpenAccount, color = Color.Transparent, shape = MaterialTheme.shapes.small) {
                    SyncLine(chip.text, error = chip.tone == SyncChip.Tone.ERROR, modifier = Modifier.padding(vertical = 6.dp))
                }
            }
            SettingsIconButton(onOpenSettings)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (week) stringResource(R.string.mode_week) else TimeFormat.dayName(ui.selectedDate.dayOfWeek),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!week) {
                    Text(
                        text = listOfNotNull(TimeFormat.dayAndMonth(ui.selectedDate), relativeDay(ui.selectedDate, ui.now.toLocalDate()))
                            .joinToString(" · "),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            chip.lucky?.let { LuckyBadge(it) }
        }
    }
}

/** „dziś”, „jutro” albo „wczoraj”; null dla dalszych dni. */
@Composable
private fun relativeDay(date: LocalDate, today: LocalDate): String? = when (date) {
    today -> stringResource(R.string.today).lowercase()
    today.plusDays(1) -> stringResource(R.string.tomorrow)
    today.minusDays(1) -> stringResource(R.string.yesterday)
    else -> null
}

@Composable
private fun ChipButton(chip: SyncChip, onOpenAccount: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (chip.tone) {
        SyncChip.Tone.OK -> colors.secondaryContainer to colors.onSecondaryContainer
        SyncChip.Tone.NEUTRAL -> colors.surfaceContainerHigh to colors.onSurfaceVariant
        SyncChip.Tone.ERROR -> colors.errorContainer to colors.onErrorContainer
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        chip.lucky?.let { LuckyBadge(it, compact = true) }
        Surface(
            onClick = onOpenAccount,
            color = container,
            contentColor = content,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.semantics { contentDescription = chip.text },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                // Niski pasek: ikona synchronizacji i sama godzina.
                if (chip.time != null) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.padding(end = 4.dp).size(14.dp))
                }
                Text(chip.time ?: chip.text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WeekHeader(ui: TodayUiState, onPrevious: () -> Unit, onNext: () -> Unit, onToday: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onPrevious) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.previous_week))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(if (ui.isCurrentWeek) R.string.this_week else R.string.week),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "${TimeFormat.dayAndMonth(ui.weekStart)} – ${TimeFormat.dayAndMonth(ui.weekStart.plusDays(6))}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.next_week))
            }
        }
        if (!ui.isCurrentWeek) {
            TextButton(onClick = onToday) { Text(stringResource(R.string.back_to_this_week)) }
        }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 24.dp),
    )
}

@Composable
private fun ExactAlarmHint(onGrant: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.exact_alarm_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.exact_alarm_text), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onGrant, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.exact_alarm_button))
            }
        }
    }
}
