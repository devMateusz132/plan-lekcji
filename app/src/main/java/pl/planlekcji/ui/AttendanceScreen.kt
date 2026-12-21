package pl.planlekcji.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pl.planlekcji.R
import pl.planlekcji.domain.AttendanceCounts
import pl.planlekcji.domain.AttendanceDay
import pl.planlekcji.domain.AttendanceEntry
import pl.planlekcji.domain.AttendanceKind
import pl.planlekcji.domain.AttendancePeriod
import pl.planlekcji.domain.AttendanceRing
import pl.planlekcji.domain.AttendanceStats
import pl.planlekcji.domain.SubjectAttendance
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.librus.LibrusErrorKind
import pl.planlekcji.ui.theme.LocalAmoled
import pl.planlekcji.ui.theme.LocalDarkTheme
import java.time.Instant
import java.time.ZoneId

/** Zakładka „Frekwencja”. */
@Composable
fun AttendanceRoute(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    viewModel: AttendanceViewModel = viewModel(factory = AttendanceViewModel.Factory),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    // Wejście do zakładki odświeża frekwencję, jeśli jest starsza niż kwadrans.
    LaunchedEffect(Unit) { viewModel.refreshIfStale() }
    AttendanceScreen(
        ui = ui,
        contentPadding = contentPadding,
        onOpenSettings = onOpenSettings,
        onRefresh = viewModel::refresh,
        onPeriod = viewModel::setPeriod,
        onView = viewModel::setView,
        onOnlyUnexcused = viewModel::setOnlyUnexcused,
    )
}

@Composable
fun AttendanceScreen(
    ui: AttendanceUiState,
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onPeriod: (AttendancePeriod) -> Unit,
    onView: (AttendanceView) -> Unit,
    onOnlyUnexcused: (Boolean) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val summary = ui.summary
    var expanded by remember { mutableStateOf<String?>(null) }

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
            item { TabHeader(stringResource(R.string.tab_attendance), ui.status.attendanceAtMillis, onOpenSettings) }
            item { PeriodPicker(ui.period, ui.hasSecondSemester, onPeriod) }
            ui.status.attendanceError?.let { error -> item { ErrorCard(error, hasData = !ui.entries.isNullOrEmpty()) } }

            when {
                ui.entries == null -> Unit
                ui.entries.isEmpty() -> item {
                    EmptyState(
                        if (ui.status.running) stringResource(R.string.attendance_loading)
                        else stringResource(R.string.attendance_empty),
                    )
                }
                summary == null || summary.total.total == 0 -> item {
                    EmptyState(stringResource(R.string.attendance_empty_period))
                }
                else -> {
                    item { SummaryCard(summary.total, onOpenAbsences = { onView(AttendanceView.DAYS) }) }
                    val atRisk = summary.subjects.filter {
                        (it.counts.percent ?: 100.0) < AttendanceStats.CLASSIFICATION_THRESHOLD
                    }
                    if (atRisk.isNotEmpty()) item { RiskCard(atRisk) }
                    item { ViewSwitch(ui.view, onView) }
                    when (ui.view) {
                        AttendanceView.SUBJECTS -> item {
                            SubjectListCard(summary.subjects, name = { it.subject }) { subject ->
                                SubjectRow(
                                    subject = subject,
                                    expanded = expanded == subject.subject,
                                    onToggle = { expanded = if (expanded == subject.subject) null else subject.subject },
                                )
                            }
                        }
                        AttendanceView.DAYS -> {
                            item {
                                FilterChip(
                                    selected = ui.onlyUnexcused,
                                    onClick = { onOnlyUnexcused(!ui.onlyUnexcused) },
                                    label = { Text(stringResource(R.string.attendance_only_unexcused)) },
                                )
                            }
                            val days = summary.days.mapNotNull { day ->
                                if (!ui.onlyUnexcused) day
                                else day.entries.filter { it.kind == AttendanceKind.ABSENT }
                                    .takeIf { it.isNotEmpty() }?.let { AttendanceDay(day.date, it) }
                            }
                            if (days.isEmpty()) {
                                item {
                                    EmptyState(
                                        stringResource(
                                            if (ui.onlyUnexcused) R.string.attendance_no_unexcused
                                            else R.string.attendance_no_absences,
                                        ),
                                    )
                                }
                            }
                            items(days, key = { "d-" + it.date }) { day -> DayCard(day) }
                        }
                    }
                }
            }
        }
    }
}

// ---------- nagłówek i przełączniki ----------

/** „7:12” dla dzisiejszej godziny, „24.11 7:12” dla starszych. */
internal fun clock(millis: Long): String {
    val time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val hour = TimeFormat.time(time.toLocalTime())
    return if (time.toLocalDate() == java.time.LocalDate.now()) hour
    else "${TimeFormat.shortDayAndDate(time.toLocalDate())} $hour"
}

@Composable
private fun PeriodPicker(selected: AttendancePeriod, hasSecondSemester: Boolean, onPeriod: (AttendancePeriod) -> Unit) {
    val options = buildList {
        add(AttendancePeriod.SEMESTER_1 to R.string.attendance_semester_1)
        if (hasSecondSemester || selected == AttendancePeriod.SEMESTER_2) add(AttendancePeriod.SEMESTER_2 to R.string.attendance_semester_2)
        add(AttendancePeriod.YEAR to R.string.attendance_year)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (period, label) ->
            FilterChip(selected = selected == period, onClick = { onPeriod(period) }, label = { Text(stringResource(label)) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewSwitch(view: AttendanceView, onView: (AttendanceView) -> Unit) {
    val options = listOf(
        AttendanceView.SUBJECTS to R.string.attendance_by_subject,
        AttendanceView.DAYS to R.string.attendance_by_day,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = view == value,
                onClick = { onView(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(stringResource(label), maxLines = 1) }
        }
    }
}

// ---------- podsumowanie ----------

/** Kółko z podziałem na rodzaje wpisów, obok liczby jako legenda. Dotknięcie pokazuje listę nieobecności. */
@Composable
private fun SummaryCard(total: AttendanceCounts, onOpenAbsences: () -> Unit) {
    val percent = total.percent ?: 100.0
    AppCard(
        modifier = Modifier.clickable(interactionSource = null, indication = null, onClick = onOpenAbsences),
        border = percentColor(percent),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
            AttendanceRingChart(total, percent, Modifier.size(120.dp))
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.attendance_total), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.attendance_missed_of, total.absences, total.total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                listOf(AttendanceKind.ABSENT, AttendanceKind.EXCUSED, AttendanceKind.LATE, AttendanceKind.RELEASED)
                    .filter { total.of(it) > 0 }
                    .forEach { kind ->
                        LegendRow(kindName(kind), total.of(kind).toString()) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(kindColor(kind)))
                        }
                    }
                // Kreska na kółku.
                LegendRow(stringResource(R.string.attendance_threshold), "75%") {
                    Box(Modifier.size(width = 10.dp, height = 2.dp).background(MaterialTheme.colorScheme.onSurface))
                }
            }
        }
    }
}

@Composable
private fun LegendRow(label: String, value: String, marker: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.width(16.dp)) { marker() }
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** Kółko frekwencji: kawałek na każdy rodzaj wpisu, z przerwami, i kreska na progu 75%. */
@Composable
private fun AttendanceRingChart(total: AttendanceCounts, percent: Double, modifier: Modifier = Modifier) {
    val sweeps = remember(total) { AttendanceRing.sweeps(total, RING_MIN_SWEEP) }
    // Przy pierwszym wejściu kółko się wypełnia, a przy zmianie semestru kawałki płynnie zmieniają długość.
    var shown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val segments = AttendanceRing.order.map { kind ->
        val sweep by animateFloatAsState(if (shown) sweeps[kind] ?: 0f else 0f, tween(700), label = kind.name)
        kindColor(kind) to sweep
    }
    val tick = MaterialTheme.colorScheme.onSurface
    val card = MaterialTheme.colorScheme.surfaceContainer
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 8.dp.toPx()
            val overhang = 4.dp.toPx() // o tyle kreska progu wystaje poza kółko
            val inset = stroke / 2 + overhang
            val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
            val radius = arcSize.width / 2
            // Zaokrąglony koniec wystaje o pół grubości; odejmujemy go, żeby przerwy były równe.
            val cap = Math.toDegrees((stroke / 2 / radius).toDouble()).toFloat()
            val visible = segments.filter { it.second > 0.5f }
            var start = -90f
            for ((color, sweep) in visible) {
                val trim = if (visible.size == 1) 0f else cap + RING_GAP / 2
                drawArc(
                    color = color,
                    startAngle = start + trim,
                    sweepAngle = (sweep - 2 * trim).coerceAtLeast(0.1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
                start += sweep
            }
            // Próg 75% liczony od góry zgodnie z zegarem wypada dokładnie po lewej stronie.
            val from = Offset(0f, center.y)
            val to = Offset(stroke + 2 * overhang, center.y)
            drawLine(card, from, to, strokeWidth = 6.dp.toPx())
            drawLine(tick, from, to, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(TimeFormat.percent(percent), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.attendance_ring_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Przerwa między kawałkami i najmniejszy kawałek, w stopniach. */
private const val RING_GAP = 3f
private const val RING_MIN_SWEEP = 13f

@Composable
private fun RiskCard(subjects: List<SubjectAttendance>) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(16.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.padding(end = 12.dp).size(20.dp))
            Column {
                Text(stringResource(R.string.attendance_risk_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    subjects.joinToString { "${it.subject} (${TimeFormat.percent(it.counts.percent ?: 0.0)})" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(stringResource(R.string.attendance_risk_text), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---------- przedmioty ----------

@Composable
private fun SubjectRow(subject: SubjectAttendance, expanded: Boolean, onToggle: () -> Unit) {
    val counts = subject.counts
    val percent = counts.percent ?: 100.0
    SubjectListRow(
        subject = subject.subject,
        value = TimeFormat.percent(percent),
        valueColor = percentColor(percent),
        expanded = expanded,
        onToggle = onToggle,
        summary = { AllowanceText(AttendanceStats.allowance(counts)) },
        details = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.attendance_missed_of, counts.absences, counts.total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                KindBadgeCount(AttendanceKind.ABSENT, counts.absent)
                KindBadgeCount(AttendanceKind.EXCUSED, counts.excused)
                KindBadgeCount(AttendanceKind.LATE, counts.late)
                KindBadgeCount(AttendanceKind.RELEASED, counts.released)
            }
            if (subject.notable.isEmpty()) {
                Text(
                    stringResource(R.string.attendance_subject_clean),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            subject.notable.forEach { entry ->
                EntryRow(entry, title = "${TimeFormat.shortDayAndDate(entry.date)} · ${stringResource(R.string.attendance_lesson_no, entry.lessonNo)}")
            }
        },
    )
}

/** Zapas do 75%: „Możesz opuścić jeszcze 4 lekcje” albo ile kolejnych lekcji trzeba odbyć. */
@Composable
private fun AllowanceText(allowance: Int) {
    val text = when {
        allowance > 0 -> stringResource(
            TimeFormat.polishPlural(
                allowance,
                R.string.attendance_can_miss_one,
                R.string.attendance_can_miss_few,
                R.string.attendance_can_miss_many,
            ),
            allowance,
        )
        allowance == 0 -> stringResource(R.string.attendance_can_miss_none)
        allowance == -1 -> stringResource(R.string.attendance_must_attend_one)
        else -> stringResource(R.string.attendance_must_attend, -allowance)
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = when {
            allowance > 0 -> MaterialTheme.colorScheme.onSurfaceVariant
            allowance == 0 -> kindColor(AttendanceKind.LATE)
            else -> kindColor(AttendanceKind.ABSENT)
        },
    )
}

@Composable
private fun KindBadgeCount(kind: AttendanceKind, count: Int) {
    if (count == 0) return
    Text(
        "${kindShort(kind)} $count",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = kindColor(kind),
    )
}

// ---------- dni ----------

@Composable
private fun DayCard(day: AttendanceDay) {
    AppCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${TimeFormat.dayName(day.date.dayOfWeek)}, ${TimeFormat.dayAndMonth(day.date)}",
                style = MaterialTheme.typography.titleSmall,
            )
            day.entries.forEach { entry ->
                EntryRow(entry, title = "${entry.lessonNo}. ${entry.subject}")
            }
        }
    }
}

@Composable
private fun EntryRow(entry: AttendanceEntry, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        KindBadge(entry)
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            entry.typeName.ifBlank { kindName(entry.kind) },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.padding(start = 8.dp).widthIn(max = 150.dp),
        )
    }
}

/** Skrót typu jak w Librusie („nb”, „u”, „sp”) na tle w kolorze rodzaju. */
@Composable
private fun KindBadge(entry: AttendanceEntry) {
    val color = kindColor(entry.kind)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .widthIn(min = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(entry.short, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
    }
}

// ---------- wspólne ----------

@Composable
internal fun AppCard(
    modifier: Modifier = Modifier,
    border: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val amoled = LocalAmoled.current
    val stroke = if (amoled) BorderStroke(1.dp, border ?: MaterialTheme.colorScheme.outlineVariant) else null
    val shape = MaterialTheme.shapes.extraLarge
    val color = MaterialTheme.colorScheme.surfaceContainer
    if (onClick != null) {
        Surface(onClick = onClick, color = color, shape = shape, border = stroke, modifier = modifier.fillMaxWidth(), content = content)
    } else {
        Surface(color = color, shape = shape, border = stroke, modifier = modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun ErrorCard(error: LibrusErrorKind, hasData: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(if (hasData) R.string.attendance_error_stale else R.string.attendance_error),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                if (error == LibrusErrorKind.UNEXPECTED) stringResource(R.string.attendance_error_unexpected) else errorMessage(error),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
internal fun EmptyState(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 24.dp),
    )
}

@Composable
private fun percentColor(percent: Double): Color = when {
    percent >= 90.0 -> kindColor(AttendanceKind.PRESENT)
    percent >= AttendanceStats.CLASSIFICATION_THRESHOLD -> kindColor(AttendanceKind.LATE)
    else -> kindColor(AttendanceKind.ABSENT)
}

/** Stałe kolory rodzajów — te same w podsumowaniu, paskach i odznakach. */
@Composable
fun kindColor(kind: AttendanceKind): Color {
    val dark = LocalDarkTheme.current
    return when (kind) {
        AttendanceKind.PRESENT -> Color(if (dark) 0xFF97C459 else 0xFF3B6D11)
        AttendanceKind.LATE -> Color(if (dark) 0xFFEF9F27 else 0xFFB26A00)
        AttendanceKind.ABSENT -> Color(if (dark) 0xFFFF8A80 else 0xFFC62828)
        AttendanceKind.EXCUSED -> Color(if (dark) 0xFF85B7EB else 0xFF185FA5)
        AttendanceKind.RELEASED -> Color(if (dark) 0xFFAFA9EC else 0xFF534AB7)
    }
}

@Composable
private fun kindShort(kind: AttendanceKind): String = stringResource(
    when (kind) {
        AttendanceKind.PRESENT -> R.string.attendance_short_present
        AttendanceKind.LATE -> R.string.attendance_short_late
        AttendanceKind.ABSENT -> R.string.attendance_short_absent
        AttendanceKind.EXCUSED -> R.string.attendance_short_excused
        AttendanceKind.RELEASED -> R.string.attendance_short_released
    },
)

@Composable
private fun kindName(kind: AttendanceKind): String = stringResource(
    when (kind) {
        AttendanceKind.PRESENT -> R.string.attendance_kind_present
        AttendanceKind.LATE -> R.string.attendance_kind_late
        AttendanceKind.ABSENT -> R.string.attendance_kind_absent
        AttendanceKind.EXCUSED -> R.string.attendance_kind_excused
        AttendanceKind.RELEASED -> R.string.attendance_kind_released
    },
)
