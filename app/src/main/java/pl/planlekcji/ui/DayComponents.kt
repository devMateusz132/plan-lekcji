package pl.planlekcji.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.getValue
import pl.planlekcji.ui.theme.LocalAmoled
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.planlekcji.R
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LessonStatus
import pl.planlekcji.domain.NextDaySummary
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.SchoolEvent
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.ui.theme.SubjectColor
import pl.planlekcji.ui.theme.subjectColor
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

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
            // Zaznaczenie płynnie „przeskakuje” na wybrany dzień.
            val background by animateColorAsState(
                if (isSelected) colors.primary else colors.primary.copy(alpha = 0f),
                tween(250),
                label = "day",
            )
            val content by animateColorAsState(
                when {
                    isSelected -> colors.onPrimary
                    isToday -> colors.primary
                    else -> colors.onSurfaceVariant
                },
                tween(250),
                label = "dayText",
            )
            Surface(
                onClick = { onSelect(date) },
                color = background,
                contentColor = content,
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
    // Zimą na karcie leży czapka śniegu (ten sam promień rogów co karty).
    SnowCapped(enabled = rememberWinterEffects(), cornerRadius = 24.dp) {
        NowCardContent(state, now)
    }
}

@Composable
private fun NowCardContent(state: ScheduleState?, now: LocalDateTime) {
    when (state) {
        is ScheduleState.InLesson -> {
            val lesson = state.lesson
            HeroCard(
                colors = subjectColor(lesson.subject),
                label = stringResource(R.string.hero_now, lesson.number),
                title = lesson.subject,
                room = lesson.room,
                countdown = TimeFormat.countdown(Duration.between(now, lesson.endAt)),
                countdownLabel = stringResource(R.string.hero_to_bell),
                progress = state.progress(now),
                footer = listOf(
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
                room = next.room,
                countdown = TimeFormat.countdown(Duration.between(now, next.startAt)),
                countdownLabel = stringResource(R.string.hero_to_lesson),
                progress = (done.toFloat() / total).coerceIn(0f, 1f),
                footer = stringResource(R.string.live_starts, TimeFormat.time(next.start)),
            )
        }
        is ScheduleState.BeforeSchool -> {
            val next = state.next
            HeroCard(
                colors = subjectColor(next.subject),
                label = stringResource(R.string.before_school_label),
                title = next.subject,
                room = next.room,
                countdown = TimeFormat.countdown(Duration.between(now, next.startAt)),
                countdownLabel = stringResource(R.string.hero_to_lesson),
                progress = null,
                footer = stringResource(R.string.live_starts, TimeFormat.time(next.start)),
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
    room: String?,
    countdown: String,
    countdownLabel: String,
    progress: Float?,
    footer: String,
) {
    // Na dzwonku karta płynnie przechodzi w kolor następnego przedmiotu.
    val container by animateColorAsState(colors.container, tween(COLOR_MILLIS), label = "container")
    val onContainer by animateColorAsState(colors.onContainer, tween(COLOR_MILLIS), label = "onContainer")
    val accent by animateColorAsState(colors.accent, tween(COLOR_MILLIS), label = "accent")
    // Postęp przesuwa się płynnie zamiast skakać co sekundę.
    val smoothProgress by animateFloatAsState(progress ?: 0f, tween(900, easing = LinearEasing), label = "progress")

    Surface(
        color = container,
        contentColor = onContainer,
        shape = RoundedCornerShape(24.dp),
        border = if (LocalAmoled.current) BorderStroke(1.dp, accent) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            SwappingText(label, MaterialTheme.typography.labelLarge, accent)
            // Sala po prawej, na wysokości przedmiotu: to druga rzecz, której się szuka.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SwappingText(
                    title,
                    MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    onContainer,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                )
                if (room != null) {
                    SwappingText(
                        stringResource(R.string.room, room),
                        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        accent,
                        modifier = Modifier.padding(start = 12.dp).widthIn(max = 140.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                Text(countdown, style = MaterialTheme.typography.displayMedium.merge(tabular), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                SwappingText(countdownLabel, MaterialTheme.typography.bodyMedium, accent, modifier = Modifier.padding(bottom = 8.dp))
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { smoothProgress },
                    color = accent,
                    trackColor = accent.copy(alpha = 0.22f),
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
            SwappingText(footer, MaterialTheme.typography.bodyMedium, accent)
        }
    }
}

private const val COLOR_MILLIS = 600

/** Tekst, który przy zmianie treści (np. nowa lekcja) zanika i wjeżdża od dołu. */
@Composable
private fun SwappingText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (fadeIn(tween(300, delayMillis = 120)) + slideInVertically(tween(300, delayMillis = 120)) { it / 3 }) togetherWith
                fadeOut(tween(150))
        },
        modifier = modifier,
        label = "text",
    ) { value ->
        Text(value, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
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

/** Od tylu minut przerwa ma podpis w planie; krótsze widać po godzinach. */
private const val LONG_BREAK_MINUTES = 15L

/**
 * Plan dnia jako spokojna lista: godzina, pasek w kolorze przedmiotu, nazwa i sala w stałej
 * kolumnie po prawej. Pełne kolorowe tło ma tylko karta „Teraz”.
 */
@Composable
fun DayTimeline(
    lessons: List<Lesson>,
    now: LocalDateTime,
    current: Lesson?,
    upcoming: Lesson?,
    events: List<SchoolEvent> = emptyList(),
) {
    val sorted = lessons.sortedWith(compareBy({ it.start }, { it.number }))
    Column {
        sorted.forEachIndexed { index, lesson ->
            val previous = sorted.getOrNull(index - 1)
            if (previous != null) {
                val gap = Duration.between(previous.end, lesson.start).toMinutes()
                if (gap >= LONG_BREAK_MINUTES) {
                    BreakLabel(gap)
                } else {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(start = LESSON_TEXT_START),
                    )
                }
            }
            TimelineRow(
                lesson = lesson,
                past = !lesson.endAt.isAfter(now),
                isCurrent = lesson == current,
                isNext = lesson == upcoming,
                events = events.filter { it.matches(lesson) },
            )
        }
    }
}

/** Karta „Jutro”: ile lekcji i od której, zmiany w planie, sprawdziany i szczęśliwy numerek. */
@Composable
fun NextDayCard(summary: NextDaySummary, today: LocalDate, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dayLabel = if (summary.date == today.plusDays(1)) {
        stringResource(R.string.tomorrow).replaceFirstChar { it.uppercase() }
    } else {
        TimeFormat.dayName(summary.date.dayOfWeek)
    }
    Surface(
        onClick = onOpen,
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        border = if (LocalAmoled.current) BorderStroke(1.dp, colors.outlineVariant) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$dayLabel · ${TimeFormat.dayAndMonth(summary.date)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                    modifier = Modifier.weight(1f),
                )
                summary.luckyNumber?.let { LuckyBadge(it.toString()) }
            }
            Text(
                stringResource(
                    R.string.next_day_lessons,
                    stringResource(
                        TimeFormat.polishPlural(summary.count, R.string.lessons_one, R.string.lessons_few, R.string.lessons_many),
                        summary.count,
                    ),
                    TimeFormat.time(summary.first.start),
                    TimeFormat.time(summary.last.end),
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.next_day_first, summary.first.subject) +
                    (summary.first.room?.let { " · " + stringResource(R.string.room, it) } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            val changes = listOfNotNull(
                summary.substitutions.takeIf { it > 0 }?.let {
                    stringResource(
                        TimeFormat.polishPlural(it, R.string.substitutions_one, R.string.substitutions_few, R.string.substitutions_many),
                        it,
                    )
                },
                summary.canceled.takeIf { it > 0 }?.let {
                    stringResource(TimeFormat.polishPlural(it, R.string.canceled_one, R.string.canceled_few, R.string.canceled_many), it)
                },
            )
            if (changes.isNotEmpty()) {
                Text(changes.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = colors.tertiary)
            }
            summary.events.forEach { event ->
                Text(
                    listOfNotNull(event.categoryLabel, event.subject, event.lessonNo?.let { stringResource(R.string.lesson_no, it) })
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (event.isTest) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (event.isTest) colors.error else colors.onSurfaceVariant,
                )
            }
        }
    }
}

/** Jedna linia pod kartą „Teraz”, np. „Za 2 dni: Sprawdzian · Fizyka”. Dotknięcie otwiera Terminarz. */
@Composable
fun NextTestLine(event: SchoolEvent, today: LocalDate, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val days = ChronoUnit.DAYS.between(today, event.date).toInt()
    val whenText = when (days) {
        0 -> stringResource(R.string.today)
        1 -> stringResource(R.string.tomorrow).replaceFirstChar { it.uppercase() }
        else -> stringResource(R.string.next_test_in_days, days)
    }
    Surface(
        onClick = onOpen,
        color = colors.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        border = if (LocalAmoled.current) BorderStroke(1.dp, colors.outlineVariant) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text(
                "$whenText: ",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (days <= 1) colors.error else colors.primary,
            )
            Text(
                listOfNotNull(event.categoryLabel, event.subject).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Początek nazwy przedmiotu w wierszu: godzina (44), odstęp (12), pasek (4), odstęp (12). */
private val LESSON_TEXT_START = 72.dp

@Composable
private fun BreakLabel(minutes: Long) {
    Text(
        text = stringResource(R.string.break_minutes, minutes),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = LESSON_TEXT_START, top = 6.dp, bottom = 6.dp),
    )
}

@Composable
private fun TimelineRow(lesson: Lesson, past: Boolean, isCurrent: Boolean, isNext: Boolean, events: List<SchoolEvent>) {
    val scheme = MaterialTheme.colorScheme
    val colors = subjectColor(lesson.subject, canceled = lesson.isCanceled)
    val strong = isCurrent || isNext
    // Na dzwonku skończona lekcja płynnie przygasa.
    val rowAlpha by animateFloatAsState(if (past && !isCurrent) 0.5f else 1f, tween(500), label = "alpha")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .alpha(rowAlpha),
    ) {
        Text(
            text = TimeFormat.time(lesson.start),
            style = MaterialTheme.typography.labelLarge.merge(tabular),
            color = if (isCurrent) colors.accent else scheme.onSurfaceVariant,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .padding(vertical = 8.dp)
                .width(4.dp)
                .fillMaxHeight()
                .background(colors.accent, CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(vertical = 12.dp)) {
            Text(
                text = lesson.subject,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
                color = if (lesson.isCanceled) scheme.onSurfaceVariant else scheme.onSurface,
                textDecoration = if (lesson.isCanceled) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LessonNote(lesson, colors, isCurrent, isNext)
            // Wpis z terminarza na tej lekcji, np. „Sprawdzian: Funkcje kwadratowe”.
            events.forEach { event ->
                Text(
                    listOf(event.categoryLabel, event.content).filter { it.isNotBlank() }.joinToString(": "),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (event.isTest) scheme.error else colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        lesson.room?.let { room ->
            val description = stringResource(R.string.room, room)
            Text(
                text = room,
                style = MaterialTheme.typography.titleMedium.merge(tabular),
                fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium,
                color = if (lesson.isCanceled) scheme.onSurfaceVariant else scheme.onSurface,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 12.dp, end = 4.dp)
                    .widthIn(max = 104.dp)
                    .semantics { contentDescription = description },
            )
        }
    }
}

/** Mały dopisek pod przedmiotem: „odwołana”, „zastępstwo”, „teraz” albo „następna”. */
@Composable
private fun LessonNote(lesson: Lesson, colors: SubjectColor, isCurrent: Boolean, isNext: Boolean) {
    val position = when {
        isCurrent -> stringResource(R.string.now_label).lowercase()
        isNext -> stringResource(R.string.next_label)
        else -> null
    }
    val (text, color) = when (lesson.status) {
        LessonStatus.CANCELED -> stringResource(R.string.canceled) to MaterialTheme.colorScheme.error
        LessonStatus.SUBSTITUTION ->
            listOfNotNull(position, stringResource(R.string.substitution)).joinToString(" · ") to MaterialTheme.colorScheme.tertiary
        LessonStatus.NORMAL -> (position ?: return) to colors.accent
    }
    Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color)
}
