package pl.planlekcji.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.LaunchedEffect
import pl.planlekcji.notify.Notifications
import java.time.LocalDate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import pl.planlekcji.PlanLekcjiApp
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import pl.planlekcji.widget.BellAlarm
import pl.planlekcji.widget.WidgetRefresher
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pl.planlekcji.R
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LessonStatus
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import java.time.Duration
import java.time.LocalDateTime

@Composable
fun TodayRoute(
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: TodayViewModel = viewModel(factory = TodayViewModel.Factory),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val app = context.applicationContext as PlanLekcjiApp
    val session by app.sessionStore.session.collectAsStateWithLifecycle()
    val syncStatus by app.syncStatus.status.collectAsStateWithLifecycle()
    val sourceText = when {
        session == null -> stringResource(R.string.sample_plan_hint)
        syncStatus.error != null && !syncStatus.running -> stringResource(R.string.sync_failed_short)
        else -> syncStatusText(syncStatus)
    }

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
        sourceText = sourceText,
        sourceIsError = session != null && syncStatus.error != null && !syncStatus.running,
        onOpenAccount = onOpenAccount,
        onOpenSettings = onOpenSettings,
        onModeChange = viewModel::setMode,
        onOpenDay = viewModel::openDay,
        showExactAlarmHint = needsExactAlarm,
        onGrantExactAlarm = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                )
            }
        },
        onPrevious = viewModel::previous,
        onNext = viewModel::next,
        onToday = viewModel::goToToday,
    )
}

@Composable
fun TodayScreen(
    ui: TodayUiState,
    sourceText: String,
    sourceIsError: Boolean,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onModeChange: (ViewMode) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    showExactAlarmHint: Boolean,
    onGrantExactAlarm: () -> Unit,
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

    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SourceBar(sourceText, sourceIsError, onOpenAccount, onOpenSettings) }
            item { UpdateBanner() }
            if (showExactAlarmHint) {
                item { ExactAlarmHint(onGrantExactAlarm) }
            }
            item { NowCard(ui.state, ui.now) }
            item { ModeSwitch(ui.mode, onModeChange) }
            item { PeriodHeader(ui, onPrevious, onNext, onToday) }

            val empty = if (ui.mode == ViewMode.DAY) ui.lessonsOfSelectedDay.isEmpty() else ui.lessonsOfSelectedWeek.isEmpty()
            if (empty) {
                item {
                    Text(
                        text = stringResource(if (ui.mode == ViewMode.DAY) R.string.no_lessons_this_day else R.string.no_lessons_this_week),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else if (ui.mode == ViewMode.WEEK) {
                item {
                    WeekGrid(
                        weekStart = ui.weekStart,
                        lessons = ui.lessonsOfSelectedWeek,
                        today = ui.now.toLocalDate(),
                        currentLesson = current,
                        onOpenDay = onOpenDay,
                    )
                }
            } else {
                items(ui.lessonsOfSelectedDay, key = { "${it.date}-${it.number}-${it.start}-${it.status}" }) { lesson ->
                    LessonRow(
                        lesson = lesson,
                        isCurrent = lesson == current,
                        isUpcoming = lesson == upcoming,
                    )
                }
            }
        }
    }
}

/** Skąd jest plan (przykładowy / Librus + czas synchronizacji), ustawienia i konto. */
@Composable
private fun SourceBar(text: String, isError: Boolean, onOpenAccount: () -> Unit, onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
        }
        IconButton(onClick = onOpenAccount) {
            Icon(Icons.Filled.AccountCircle, contentDescription = stringResource(R.string.account))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeSwitch(mode: ViewMode, onModeChange: (ViewMode) -> Unit) {
    val options = listOf(ViewMode.DAY to R.string.mode_day, ViewMode.WEEK to R.string.mode_week)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (option, label) ->
            SegmentedButton(
                selected = mode == option,
                onClick = { onModeChange(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun ExactAlarmHint(onGrant: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.medium,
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

@Composable
private fun NowCard(state: ScheduleState?, now: LocalDateTime) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (state) {
                null -> Text(stringResource(R.string.loading))

                is ScheduleState.InLesson -> {
                    CardLabel(stringResource(R.string.now_label))
                    Text(state.lesson.subject, style = MaterialTheme.typography.headlineMedium)
                    state.lesson.room?.let { Text(stringResource(R.string.room, it)) }
                    LinearProgressIndicator(
                        progress = { state.progress(now) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                    )
                    Text(
                        stringResource(R.string.ends_in, TimeFormat.countdown(Duration.between(now, state.lesson.endAt))),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = state.next?.let { stringResource(R.string.next_lesson, lessonSummary(it)) }
                            ?: stringResource(R.string.last_lesson),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                is ScheduleState.Break -> UpcomingLesson(stringResource(R.string.break_label), state.next, now)

                is ScheduleState.BeforeSchool -> UpcomingLesson(stringResource(R.string.before_school_label), state.next, now)

                is ScheduleState.NoMoreToday -> {
                    CardLabel(stringResource(R.string.no_more_today_label))
                    val next = state.next
                    val day = if (next.date == now.toLocalDate().plusDays(1)) {
                        stringResource(R.string.tomorrow)
                    } else {
                        TimeFormat.dayName(next.date.dayOfWeek).lowercase()
                    }
                    Text(
                        stringResource(R.string.next_school_day, day, TimeFormat.time(next.start)),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(lessonSummary(next), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                ScheduleState.NothingPlanned -> Text(
                    stringResource(R.string.nothing_planned),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun UpcomingLesson(label: String, next: Lesson, now: LocalDateTime) {
    CardLabel(label)
    Text(
        stringResource(R.string.starts_in, TimeFormat.countdown(Duration.between(now, next.startAt))),
        style = MaterialTheme.typography.headlineMedium,
    )
    Text(lessonSummary(next), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun CardLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun lessonSummary(lesson: Lesson): String =
    listOfNotNull(lesson.subject, lesson.room?.let { stringResource(R.string.room, it) }).joinToString(" · ")

/** Nagłówek z wybranym dniem albo tygodniem i strzałkami. */
@Composable
private fun PeriodHeader(
    ui: TodayUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
) {
    val week = ui.mode == ViewMode.WEEK
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onPrevious) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(if (week) R.string.previous_week else R.string.previous_day),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                if (week) {
                    Text(
                        text = stringResource(if (ui.isCurrentWeek) R.string.this_week else R.string.week),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "${TimeFormat.dayAndMonth(ui.weekStart)} – ${TimeFormat.dayAndMonth(ui.weekStart.plusDays(6))}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val dayName = TimeFormat.dayName(ui.selectedDate.dayOfWeek)
                    Text(
                        text = if (ui.isToday) "${stringResource(R.string.today)} · $dayName" else dayName,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = TimeFormat.dayAndMonth(ui.selectedDate),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onNext) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(if (week) R.string.next_week else R.string.next_day),
                )
            }
        }
        val away = if (week) !ui.isCurrentWeek else !ui.isToday
        if (away) {
            TextButton(onClick = onToday) {
                Text(stringResource(if (week) R.string.back_to_this_week else R.string.back_to_today))
            }
        }
    }
}

@Composable
private fun LessonRow(lesson: Lesson, isCurrent: Boolean, isUpcoming: Boolean) {
    val colors = MaterialTheme.colorScheme
    val container = when {
        isCurrent -> colors.primaryContainer
        isUpcoming -> colors.secondaryContainer
        else -> colors.surfaceContainerLow
    }
    Surface(
        color = container,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (lesson.isCanceled) 0.6f else 1f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = lesson.number.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = colors.primary,
                modifier = Modifier.width(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lesson.subject,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (lesson.isCanceled) TextDecoration.LineThrough else null,
                )
                val details = listOfNotNull(lesson.room?.let { stringResource(R.string.room, it) }, lesson.teacher)
                if (details.isNotEmpty()) {
                    Text(
                        text = details.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                when (lesson.status) {
                    LessonStatus.CANCELED -> Text(
                        stringResource(R.string.canceled),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.error,
                    )
                    LessonStatus.SUBSTITUTION -> Text(
                        stringResource(R.string.substitution),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.tertiary,
                    )
                    LessonStatus.NORMAL -> Unit
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(TimeFormat.time(lesson.start), style = MaterialTheme.typography.bodyLarge)
                Text(
                    TimeFormat.time(lesson.end),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}
