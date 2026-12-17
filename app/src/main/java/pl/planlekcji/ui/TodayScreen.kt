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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.notify.Notifications
import pl.planlekcji.widget.BellAlarm
import pl.planlekcji.widget.WidgetRefresher
import java.time.LocalDate

/** Ekran dnia i tygodnia (zakładki „Dziś” i „Tydzień” w dolnym pasku). */
@Composable
fun TodayRoute(
    mode: ViewMode,
    contentPadding: PaddingValues,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowDay: () -> Unit,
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
        else -> SyncChip(syncStatusChipText(syncStatus), SyncChip.Tone.OK)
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
            onShowDay()
        },
        onPrevious = viewModel::previous,
        onNext = viewModel::next,
        onToday = viewModel::goToToday,
    )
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
) {
    val current = (ui.state as? ScheduleState.InLesson)?.lesson
    val upcoming = when (val s = ui.state) {
        is ScheduleState.Break -> s.next
        is ScheduleState.BeforeSchool -> s.next
        else -> null
    }
    val week = ui.mode == ViewMode.WEEK
    val direction = LocalLayoutDirection.current

    if (week && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        LandscapeWeek(ui, contentPadding, chip, current, onOpenAccount, onOpenSettings, onOpenDay, onPrevious, onNext, onToday)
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
            IconButton(onClick = onPrevious) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.previous_week))
            }
            Text(
                stringResource(if (ui.isCurrentWeek) R.string.this_week else R.string.week),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "  ${TimeFormat.dayAndMonth(ui.weekStart)} – ${TimeFormat.dayAndMonth(ui.weekStart.plusDays(6))}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = onNext) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.next_week))
            }
            if (!ui.isCurrentWeek) {
                TextButton(onClick = onToday) { Text(stringResource(R.string.back_to_this_week)) }
            }
            Spacer(Modifier.weight(1f))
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
data class SyncChip(val text: String, val tone: Tone, val lucky: String? = null) {
    enum class Tone { OK, NEUTRAL, ERROR }
}

@Composable
private fun ScreenHeader(ui: TodayUiState, chip: SyncChip, onOpenAccount: () -> Unit, onOpenSettings: () -> Unit) {
    val week = ui.mode == ViewMode.WEEK
    // Dwa piętra, jak w Ocenach i Frekwencji: u góry mała linia z dniem i stanem Librusa
    // oraz zębatka, niżej duża data i szczęśliwy numerek. Data ma całą szerokość.
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            SyncStatusLine(
                prefix = if (week) null else TimeFormat.dayName(ui.selectedDate.dayOfWeek),
                chip = chip,
                onOpenAccount = onOpenAccount,
                modifier = Modifier.weight(1f),
            )
            SettingsIconButton(onOpenSettings)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (week) stringResource(R.string.mode_week) else TimeFormat.dayAndMonth(ui.selectedDate),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            chip.lucky?.let { LuckyBadge(it, large = true) }
        }
    }
}

/**
 * Mała linia stanu, np. „czwartek · Librus 14:58”. Dotknięcie stanu otwiera konto Librus,
 * a przy błędzie tekst stanu jest czerwony.
 */
@Composable
private fun SyncStatusLine(prefix: String?, chip: SyncChip, onOpenAccount: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val statusColor = if (chip.tone == SyncChip.Tone.ERROR) colors.error else colors.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        if (prefix != null) {
            Text(
                "$prefix · ",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Surface(
            onClick = onOpenAccount,
            color = Color.Transparent,
            contentColor = statusColor,
            shape = MaterialTheme.shapes.small,
        ) {
            Text(
                text = if (chip.tone == SyncChip.Tone.OK) "${chip.text} ✓" else chip.text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
    }
}

/** Plakietka szczęśliwego numerka, np. „🍀 12”; w nagłówku dnia większa, na wysokości daty. */
@Composable
private fun LuckyBadge(lucky: String, large: Boolean = false) {
    val description = stringResource(R.string.lucky_number_description, lucky)
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(
            stringResource(R.string.lucky_number_chip, lucky),
            style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
            modifier = if (large) {
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            } else {
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            },
        )
    }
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
        chip.lucky?.let { LuckyBadge(it) }
        Surface(onClick = onOpenAccount, color = container, contentColor = content, shape = MaterialTheme.shapes.extraLarge) {
            Text(chip.text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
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
