package pl.planlekcji.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.planlekcji.R
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LessonStatus
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.ui.theme.SubjectColor
import pl.planlekcji.ui.theme.subjectColor
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

private val shortDays = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")

/** Cyfry o stałej szerokości — odliczanie nie „skacze”. */
private val tabular = TextStyle(fontFeatureSettings = "tnum")

/** Pasek dni tygodnia (pon–pt, weekend tylko gdy wybrany albo ma lekcje). */
@Composable
fun DayStrip(
    weekStart: LocalDate,
    selected: LocalDate,
    today: LocalDate,
    weekLessons: List<Lesson>,
    onSelect: (LocalDate) -> Unit,
) {
    val days = (0L..6L).map { weekStart.plusDays(it) }.filter { date ->
        date.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) || date == selected || weekLessons.any { it.date == date }
    }
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        days.forEach { date ->
            val isSelected = date == selected
            val isToday = date == today
            Surface(
                onClick = { onSelect(date) },
                color = if (isSelected) colors.onSurface else Color.Transparent,
                contentColor = when {
                    isSelected -> colors.surface
                    isToday -> colors.primary
                    else -> colors.onSurfaceVariant
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 6.dp)) {
                    Text(shortDays[date.dayOfWeek.value - 1], style = MaterialTheme.typography.labelMedium)
                    Text(
                        date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    // Kropka pod dzisiejszym dniem.
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(4.dp)
                            .background(if (isToday && !isSelected) colors.primary else Color.Transparent, CircleShape),
                    )
                }
            }
        }
    }
}

/** Duża karta „Teraz” w kolorze bieżącego (albo najbliższego) przedmiotu. */
@Composable
fun NowCard(state: ScheduleState?, now: LocalDateTime) {
    when (state) {
        is ScheduleState.InLesson -> {
            val lesson = state.lesson
            HeroCard(
                colors = subjectColor(lesson.subject),
                label = stringResource(R.string.hero_now, lesson.number),
                title = lesson.subject,
                countdown = TimeFormat.countdown(Duration.between(now, lesson.endAt)),
                countdownLabel = stringResource(R.string.hero_to_bell),
                progress = state.progress(now),
                footer = listOfNotNull(
                    lesson.room?.let { stringResource(R.string.room, it) },
                    stringResource(R.string.hero_until, TimeFormat.time(lesson.end)),
                    state.next?.let { stringResource(R.string.hero_then, it.subject) } ?: stringResource(R.string.hero_last),
                ).joinToString(" · "),
            )
        }
        is ScheduleState.Break -> {
            val next = state.next
            val total = Duration.between(state.previous.endAt, next.startAt).toMillis().coerceAtLeast(1)
            val done = Duration.between(state.previous.endAt, now).toMillis()
            HeroCard(
                colors = subjectColor(next.subject),
                label = stringResource(R.string.hero_break, next.number),
                title = next.subject,
                countdown = TimeFormat.countdown(Duration.between(now, next.startAt)),
                countdownLabel = stringResource(R.string.hero_to_lesson),
                progress = (done.toFloat() / total).coerceIn(0f, 1f),
                footer = listOfNotNull(
                    next.room?.let { stringResource(R.string.room, it) },
                    stringResource(R.string.live_starts, TimeFormat.time(next.start)),
                ).joinToString(" · "),
            )
        }
        is ScheduleState.BeforeSchool -> {
            val next = state.next
            HeroCard(
                colors = subjectColor(next.subject),
                label = stringResource(R.string.before_school_label),
                title = next.subject,
                countdown = TimeFormat.countdown(Duration.between(now, next.startAt)),
                countdownLabel = stringResource(R.string.hero_to_lesson),
                progress = null,
                footer = listOfNotNull(
                    next.room?.let { stringResource(R.string.room, it) },
                    stringResource(R.string.live_starts, TimeFormat.time(next.start)),
                ).joinToString(" · "),
            )
        }
        is ScheduleState.NoMoreToday -> {
            val next = state.next
            val day = if (next.date == now.toLocalDate().plusDays(1)) {
                stringResource(R.string.tomorrow)
            } else {
                TimeFormat.dayName(next.date.dayOfWeek).lowercase()
            }
            QuietCard(
                label = stringResource(R.string.hero_free),
                title = stringResource(R.string.hero_first_lesson, day, TimeFormat.time(next.start)),
                footer = listOfNotNull(next.subject, next.room?.let { stringResource(R.string.room, it) }).joinToString(" · "),
                accent = subjectColor(next.subject).accent,
            )
        }
        ScheduleState.NothingPlanned -> QuietCard(
            label = stringResource(R.string.hero_free),
            title = stringResource(R.string.nothing_planned),
            footer = null,
            accent = MaterialTheme.colorScheme.outline,
        )
        null -> QuietCard(stringResource(R.string.loading), "", null, MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun HeroCard(
    colors: SubjectColor,
    label: String,
    title: String,
    countdown: String,
    countdownLabel: String,
    progress: Float?,
    footer: String,
) {
    Surface(color = colors.container, contentColor = colors.onContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = colors.accent)
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                Text(countdown, style = MaterialTheme.typography.displayMedium.merge(tabular), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(countdownLabel, style = MaterialTheme.typography.bodyMedium, color = colors.accent, modifier = Modifier.padding(bottom = 8.dp))
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = colors.accent,
                    trackColor = colors.accent.copy(alpha = 0.22f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .padding(top = 0.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(footer, style = MaterialTheme.typography.bodyMedium, color = colors.accent)
        }
    }
}

@Composable
private fun QuietCard(label: String, title: String, footer: String?, accent: Color) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(48.dp)
                    .background(accent, RoundedCornerShape(3.dp)),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                footer?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/** Oś dnia: godzina po lewej, lekcja w kolorze przedmiotu, przerwy jako cienkie wpisy. */
@Composable
fun DayTimeline(lessons: List<Lesson>, now: LocalDateTime, current: Lesson?, upcoming: Lesson?) {
    val sorted = lessons.sortedWith(compareBy({ it.start }, { it.number }))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        sorted.forEachIndexed { index, lesson ->
            val previous = sorted.getOrNull(index - 1)
            if (previous != null) {
                val gap = Duration.between(previous.end, lesson.start).toMinutes()
                if (gap > 0) BreakLabel(gap)
            }
            TimelineRow(
                lesson = lesson,
                past = !lesson.endAt.isAfter(now),
                isCurrent = lesson == current,
                isNext = lesson == upcoming,
            )
        }
    }
}

@Composable
private fun BreakLabel(minutes: Long) {
    Text(
        text = stringResource(R.string.break_minutes, minutes),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(start = 56.dp, top = 2.dp, bottom = 2.dp),
    )
}

@Composable
private fun TimelineRow(lesson: Lesson, past: Boolean, isCurrent: Boolean, isNext: Boolean) {
    val colors = subjectColor(lesson.subject, canceled = lesson.isCanceled)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (past && !isCurrent) 0.5f else 1f),
    ) {
        Text(
            text = TimeFormat.time(lesson.start),
            style = MaterialTheme.typography.labelLarge.merge(tabular),
            color = if (isCurrent) colors.accent else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
        Spacer(Modifier.width(12.dp))
        Surface(
            color = colors.container,
            contentColor = colors.onContainer,
            shape = RoundedCornerShape(14.dp),
            border = if (isCurrent) BorderStroke(1.5.dp, colors.accent) else null,
            modifier = Modifier.weight(1f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = lesson.subject,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isCurrent || isNext) FontWeight.SemiBold else FontWeight.Medium,
                        textDecoration = if (lesson.isCanceled) TextDecoration.LineThrough else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    lesson.room?.let {
                        Text(stringResource(R.string.room, it), style = MaterialTheme.typography.bodySmall, color = colors.accent)
                    }
                }
                Spacer(Modifier.width(8.dp))
                TrailingBadge(lesson, colors, past, isCurrent, isNext)
            }
        }
    }
}

@Composable
private fun TrailingBadge(lesson: Lesson, colors: SubjectColor, past: Boolean, isCurrent: Boolean, isNext: Boolean) {
    when {
        lesson.status == LessonStatus.CANCELED -> Text(
            stringResource(R.string.canceled),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
        )
        lesson.status == LessonStatus.SUBSTITUTION -> Pill(stringResource(R.string.substitution), colors)
        isCurrent -> Pill(stringResource(R.string.now_label).lowercase(), colors)
        isNext -> Text(stringResource(R.string.next_label), style = MaterialTheme.typography.labelMedium, color = colors.accent)
        past -> Icon(Icons.Filled.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun Pill(text: String, colors: SubjectColor) {
    Surface(color = colors.accent.copy(alpha = 0.18f), contentColor = colors.onContainer, shape = CircleShape) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}
