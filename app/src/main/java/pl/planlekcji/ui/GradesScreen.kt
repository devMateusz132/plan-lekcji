package pl.planlekcji.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pl.planlekcji.R
import pl.planlekcji.domain.Grade
import pl.planlekcji.domain.GradeKind
import pl.planlekcji.domain.GradeStats
import pl.planlekcji.domain.SchoolEvent
import pl.planlekcji.domain.SubjectGrades
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.librus.LibrusErrorKind
import pl.planlekcji.ui.theme.LocalDarkTheme
import pl.planlekcji.ui.theme.subjectColor
import java.time.LocalDate
import java.util.Locale

/** Zakładka „Oceny”: oceny z przedmiotów i terminarz (sprawdziany, kartkówki). */
@Composable
fun GradesRoute(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    initialView: GradesView = GradesView.GRADES,
    viewModel: GradesViewModel = viewModel(factory = GradesViewModel.factory(initialView)),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshIfStale() }
    GradesScreen(
        ui = ui,
        contentPadding = contentPadding,
        onOpenSettings = onOpenSettings,
        onRefresh = viewModel::refresh,
        onSemester = viewModel::setSemester,
        onView = viewModel::setView,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(
    ui: GradesUiState,
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onSemester: (Int?) -> Unit,
    onView: (GradesView) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }

    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = ui.status.running,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        state = pullState,
        // Kółko odświeżania wysuwa się spod paska stanu, a nie zza niego na nagłówek.
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = ui.status.running,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = contentPadding.calculateTopPadding()),
            )
        },
    ) {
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
            item { Header(ui, onRefresh, onOpenSettings) }
            item { ViewSwitch(ui.view, onView) }

            when (ui.view) {
                GradesView.GRADES -> {
                    item { SemesterPicker(ui.semester, ui.hasSecondSemester, onSemester) }
                    ui.status.gradesError?.let { error -> item { GradesErrorCard(error, hasData = !ui.grades.isNullOrEmpty()) } }
                    when {
                        ui.grades == null -> Unit
                        ui.grades.isEmpty() -> item {
                            EmptyState(stringResource(if (ui.status.running) R.string.grades_loading else R.string.grades_empty))
                        }
                        ui.subjects.isEmpty() -> item { EmptyState(stringResource(R.string.grades_empty_period)) }
                        else -> {
                            item { OverallCard(ui.overall, ui.subjects.count { it.average != null }) }
                            if (ui.recent.isNotEmpty()) item { RecentCard(ui.recent, ui.grades) }
                            items(ui.subjects, key = { "g-" + it.subject }) { subject ->
                                SubjectGradesCard(
                                    subject = subject,
                                    expanded = expanded == subject.subject,
                                    onToggle = { expanded = if (expanded == subject.subject) null else subject.subject },
                                )
                            }
                        }
                    }
                }
                GradesView.EVENTS -> {
                    if (ui.events.isEmpty()) {
                        item { EmptyState(stringResource(R.string.events_empty)) }
                    } else {
                        ui.events.groupBy { it.date }.forEach { (date, events) ->
                            item(key = "e-$date") { EventDayCard(date, events) }
                        }
                    }
                }
            }
        }
    }
}

// ---------- nagłówek i przełączniki ----------

@Composable
private fun Header(ui: GradesUiState, onRefresh: () -> Unit, onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = ui.status.gradesAtMillis?.let { stringResource(R.string.attendance_updated, clock(it)) }
                    ?: stringResource(R.string.app_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(stringResource(R.string.tab_grades), style = MaterialTheme.typography.headlineMedium)
        }
        if (ui.status.running) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(12.dp).size(24.dp))
        } else {
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.grades_refresh))
            }
        }
        SettingsIconButton(onOpenSettings)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewSwitch(view: GradesView, onView: (GradesView) -> Unit) {
    val options = listOf(GradesView.GRADES to R.string.grades_view_grades, GradesView.EVENTS to R.string.grades_view_events)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = view == value,
                onClick = { onView(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(stringResource(label), maxLines = 1) }
        }
    }
}

@Composable
private fun SemesterPicker(selected: Int?, hasSecondSemester: Boolean, onSemester: (Int?) -> Unit) {
    val options = buildList {
        add(1 to R.string.attendance_semester_1)
        if (hasSecondSemester || selected == 2) add(2 to R.string.attendance_semester_2)
        add(null to R.string.attendance_year)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = selected == value, onClick = { onSemester(value) }, label = { Text(stringResource(label)) })
        }
    }
}

// ---------- podsumowanie ----------

@Composable
private fun OverallCard(overall: Double?, subjectsWithAverage: Int) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(20.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.grades_overall), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.grades_overall_hint, subjectsWithAverage),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                overall?.let(::formatAverage) ?: "-",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = overall?.let { gradeColor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentCard(recent: List<Grade>, all: List<Grade>) {
    AppCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.grades_recent), style = MaterialTheme.typography.titleSmall)
            recent.forEach { grade ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GradeGroupBadge(GradeStats.improvedBy(grade, all) + grade)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(grade.subject, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(grade.category.takeIf { it.isNotBlank() }, TimeFormat.shortDayAndDate(grade.date)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ---------- przedmioty ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectGradesCard(subject: SubjectGrades, expanded: Boolean, onToggle: () -> Unit) {
    AppCard(onClick = onToggle, modifier = Modifier.animateContentSize()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(subjectColor(subject.subject).accent))
                Spacer(Modifier.width(10.dp))
                Text(
                    subject.subject,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    subject.average?.let(::formatAverage) ?: "-",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = subject.average?.let { gradeColor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Oceny w jednym przewijanym wierszu, od najnowszej; poprawa razem z poprawioną oceną w nawiasie.
            val groups = GradeStats.groups(subject.grades)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                groups.forEach { GradeGroupBadge(it) }
            }
            subject.summary.forEach { grade ->
                Text(
                    "${kindLabel(grade.kind)}: ${grade.value}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = grade.numeric?.let { gradeColor(it) } ?: MaterialTheme.colorScheme.onSurface,
                )
            }
            AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                    groups.forEach { group -> GradeRow(group.last(), improved = group.dropLast(1)) }
                }
            }
        }
    }
}

@Composable
private fun GradeRow(grade: Grade, improved: List<Grade>) {
    Row(verticalAlignment = Alignment.Top) {
        GradeGroupBadge(improved + grade)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                grade.category.ifBlank { stringResource(R.string.grades_no_category) },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    TimeFormat.shortDayAndDate(grade.date),
                    grade.weight?.let { stringResource(R.string.grades_weight, it) },
                    if (!grade.countsToAverage) stringResource(R.string.grades_not_counted) else null,
                    grade.teacher,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (improved.isNotEmpty()) {
                Text(
                    stringResource(
                        R.string.grades_improvement_of,
                        improved.joinToString(", ") { "${it.value} (${TimeFormat.shortDayAndDate(it.date)})" },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            grade.comment?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Ocena jak w Librusie, na tle w kolorze zależnym od wartości. */
@Composable
private fun GradeBadge(grade: Grade) {
    val color = grade.numeric?.let { gradeColor(it) } ?: MaterialTheme.colorScheme.outline
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .widthIn(min = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            grade.value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}

/** Jedna ocena albo poprawa z poprawianymi ocenami w nawiasie kwadratowym, jak w Librusie „[1 4]”. */
@Composable
private fun GradeGroupBadge(group: List<Grade>) {
    if (group.size == 1) {
        GradeBadge(group.single())
        return
    }
    val bracket = MaterialTheme.colorScheme.onSurfaceVariant
    val description = stringResource(R.string.grades_improvement_description, group.dropLast(1).joinToString(", ") { it.value }, group.last().value)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Text("[", style = MaterialTheme.typography.titleMedium, color = bracket)
        group.forEach { GradeBadge(it) }
        Text("]", style = MaterialTheme.typography.titleMedium, color = bracket)
    }
}

// ---------- terminarz ----------

@Composable
private fun EventDayCard(date: LocalDate, events: List<SchoolEvent>) {
    val today = LocalDate.now()
    val title = when (date) {
        today -> stringResource(R.string.today)
        today.plusDays(1) -> stringResource(R.string.tomorrow).replaceFirstChar { it.uppercase() }
        else -> TimeFormat.dayName(date.dayOfWeek)
    }
    AppCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("$title, ${TimeFormat.dayAndMonth(date)}", style = MaterialTheme.typography.titleSmall)
            events.forEach { EventRow(it) }
        }
    }
}

@Composable
private fun EventRow(event: SchoolEvent) {
    val accent = if (event.isTest) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(verticalAlignment = Alignment.Top) {
        Surface(color = accent.copy(alpha = 0.14f), contentColor = accent, shape = RoundedCornerShape(8.dp)) {
            Text(
                event.categoryLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).widthIn(max = 120.dp),
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                listOfNotNull(event.subject, event.lessonNo?.let { stringResource(R.string.lesson_no, it) }).joinToString(" · ")
                    .ifBlank { event.categoryLabel },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            if (event.content.isNotBlank()) {
                Text(event.content, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---------- wspólne ----------

@Composable
private fun GradesErrorCard(error: LibrusErrorKind, hasData: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(if (hasData) R.string.grades_error_stale else R.string.grades_error), style = MaterialTheme.typography.titleSmall)
            Text(
                if (error == LibrusErrorKind.UNEXPECTED) stringResource(R.string.grades_error_unexpected) else errorMessage(error),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun kindLabel(kind: GradeKind): String = stringResource(
    when (kind) {
        GradeKind.SEMESTER_PROPOSAL -> R.string.grade_kind_semester_proposal
        GradeKind.SEMESTER -> R.string.grade_kind_semester
        GradeKind.FINAL_PROPOSAL -> R.string.grade_kind_final_proposal
        GradeKind.FINAL -> R.string.grade_kind_final
        GradeKind.NORMAL -> R.string.grades_view_grades
    },
)

/** Kolor oceny albo średniej: od czerwieni (1) do zieleni (6). */
@Composable
fun gradeColor(value: Double): Color {
    val dark = LocalDarkTheme.current
    return when {
        value >= 5.5 -> Color(if (dark) 0xFF97C459 else 0xFF2E7D32)
        value >= 4.5 -> Color(if (dark) 0xFFB5D77A else 0xFF558B2F)
        value >= 3.5 -> Color(if (dark) 0xFF85B7EB else 0xFF185FA5)
        value >= 2.5 -> Color(if (dark) 0xFFEFC45A else 0xFF9A6A00)
        value >= 1.5 -> Color(if (dark) 0xFFEF9F27 else 0xFFB26A00)
        else -> Color(if (dark) 0xFFFF8A80 else 0xFFC62828)
    }
}

private val polish: Locale = Locale.forLanguageTag("pl-PL")

/** Średnia z dwoma miejscami po przecinku: „4,67”. */
fun formatAverage(value: Double): String = String.format(polish, "%.2f", value)
