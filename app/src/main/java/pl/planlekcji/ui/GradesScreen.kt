package pl.planlekcji.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import pl.planlekcji.domain.OverallAverage
import pl.planlekcji.domain.OverallKind
import pl.planlekcji.domain.SubjectGrades
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.librus.LibrusErrorKind
import pl.planlekcji.ui.theme.LocalDarkTheme
import java.util.Locale

/** Zakładka „Oceny”. */
@Composable
fun GradesRoute(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    viewModel: GradesViewModel = viewModel(factory = GradesViewModel.Factory),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshIfStale() }
    GradesScreen(
        ui = ui,
        contentPadding = contentPadding,
        onOpenSettings = onOpenSettings,
        onRefresh = viewModel::refresh,
        onSemester = viewModel::setSemester,
    )
}

@Composable
fun GradesScreen(
    ui: GradesUiState,
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onSemester: (Int?) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }

    RefreshBox(ui.status.running, onRefresh, contentPadding) {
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
            item { TabHeader(stringResource(R.string.tab_grades), ui.status.gradesAtMillis, onOpenSettings) }
            item { SemesterPicker(ui.semester, ui.hasSecondSemester, onSemester) }
            ui.status.gradesError?.let { error -> item { GradesErrorCard(error, hasData = !ui.grades.isNullOrEmpty()) } }
            when {
                ui.grades == null -> Unit
                ui.grades.isEmpty() -> item {
                    EmptyState(stringResource(if (ui.status.running) R.string.grades_loading else R.string.grades_empty))
                }
                ui.subjects.isEmpty() -> item { EmptyState(stringResource(R.string.grades_empty_period)) }
                else -> {
                    ui.overall?.let { overall -> item { OverallCard(overall, wholeYear = ui.semester == null) } }
                    if (ui.recent.isNotEmpty()) item { RecentCard(ui.recent, ui.grades) }
                    item {
                        SubjectListCard(ui.subjects, name = { it.subject }) { subject ->
                            SubjectGradesRow(
                                subject = subject,
                                expanded = expanded == subject.subject,
                                onToggle = { expanded = if (expanded == subject.subject) null else subject.subject },
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------- wybór okresu ----------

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

/** Średnia śródroczna albo roczna; bez tych ocen (i propozycji) średnia z ocen cząstkowych, wyraźnie podpisana. */
@Composable
private fun OverallCard(overall: OverallAverage, wholeYear: Boolean) {
    val title = when (overall.kind) {
        OverallKind.ISSUED -> if (wholeYear) R.string.grades_overall_final else R.string.grades_overall_semester
        OverallKind.PREDICTED -> if (wholeYear) R.string.grades_overall_final_predicted else R.string.grades_overall_semester_predicted
        OverallKind.PARTIAL -> R.string.grades_overall_partial
    }
    val hint = when (overall.kind) {
        OverallKind.ISSUED -> stringResource(R.string.grades_overall_issued_hint, overall.counted, overall.total)
        OverallKind.PREDICTED ->
            stringResource(R.string.grades_overall_predicted_hint, overall.counted - overall.proposals, overall.proposals, overall.total)
        OverallKind.PARTIAL ->
            stringResource(if (wholeYear) R.string.grades_overall_no_final_hint else R.string.grades_overall_no_semester_hint, overall.counted)
    }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(20.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (overall.withoutReligion) {
                    Text(
                        stringResource(R.string.grades_overall_without_religion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                overall.value?.let(::formatAverage) ?: "-",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = overall.value?.let { gradeColor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun SubjectGradesRow(subject: SubjectGrades, expanded: Boolean, onToggle: () -> Unit) {
    val groups = GradeStats.groups(subject.grades)
    SubjectListRow(
        subject = subject.subject,
        value = subject.average?.let(::formatAverage) ?: "-",
        valueColor = subject.average?.let { gradeColor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
        expanded = expanded,
        onToggle = onToggle,
        summary = {
            // Oceny w jednym przewijanym wierszu, od najnowszej; poprawa razem z poprawioną oceną w nawiasie.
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
        },
        details = { groups.forEach { group -> GradeRow(group.last(), improved = group.dropLast(1)) } },
    )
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
