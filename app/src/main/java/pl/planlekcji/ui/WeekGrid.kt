package pl.planlekcji.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import pl.planlekcji.ui.theme.LocalAmoled
import pl.planlekcji.ui.theme.subjectColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LessonStatus
import pl.planlekcji.domain.SubjectNames
import pl.planlekcji.domain.TimeFormat
import java.time.DayOfWeek
import java.time.LocalDate

private val shortDayNames = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")
private val numberColumn = 34.dp
private val cellHeight = 58.dp

/**
 * Tydzień jako tabela: kolumny to dni (pon–pt, weekend tylko gdy ma lekcje), wiersze to numery lekcji.
 * Dotknięcie dnia lub komórki otwiera ten dzień.
 */
@Composable
fun WeekGrid(
    weekStart: LocalDate,
    lessons: List<Lesson>,
    today: LocalDate,
    currentLesson: Lesson?,
    onOpenDay: (LocalDate) -> Unit,
) {
    val days = (0L..6L).map { weekStart.plusDays(it) }.filter { date ->
        date.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) || lessons.any { it.date == date }
    }
    val numbers = lessons.map { it.number }.distinct().sorted()
    val colors = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.width(numberColumn))
            days.forEach { date ->
                val isToday = date == today
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenDay(date) }
                        .padding(vertical = 4.dp),
                ) {
                    Text(
                        shortDayNames[date.dayOfWeek.value - 1],
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isToday) colors.primary else colors.onSurfaceVariant,
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (isToday) colors.primary else colors.surface,
                        contentColor = if (isToday) colors.onPrimary else colors.onSurface,
                    ) {
                        Text(
                            date.dayOfMonth.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(28.dp).padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }

        numbers.forEach { number ->
            Row(modifier = Modifier.fillMaxWidth()) {
                val start = lessons.firstOrNull { it.number == number }?.start
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.width(numberColumn).height(cellHeight),
                ) {
                    Text(number.toString(), style = MaterialTheme.typography.titleSmall, color = colors.primary)
                    start?.let {
                        Text(TimeFormat.time(it), fontSize = 9.sp, color = colors.onSurfaceVariant)
                    }
                }
                days.forEach { date ->
                    val entries = lessons.filter { it.date == date && it.number == number }
                    val main = entries.firstOrNull { !it.isCanceled } ?: entries.firstOrNull()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(cellHeight)
                            .padding(1.5.dp),
                    ) {
                        if (main != null) WeekCell(main, isCurrent = main == currentLesson) { onOpenDay(date) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekCell(lesson: Lesson, isCurrent: Boolean, onClick: () -> Unit) {
    // Kolor przedmiotu (ten sam co na osi dnia i widgetach); odwołane szare, bieżąca z obramowaniem.
    val subject = subjectColor(lesson.subject, canceled = lesson.isCanceled)
    val content = subject.onContainer
    Surface(
        onClick = onClick,
        color = subject.container,
        contentColor = content,
        shape = RoundedCornerShape(8.dp),
        border = when {
            isCurrent -> BorderStroke(1.5.dp, subject.accent)
            lesson.status == LessonStatus.SUBSTITUTION -> BorderStroke(1.dp, subject.accent.copy(alpha = 0.7f))
            // AMOLED: komórki prawie czarne, więc kolor przedmiotu jest w obramowaniu.
            LocalAmoled.current -> BorderStroke(1.dp, subject.accent.copy(alpha = 0.55f))
            else -> null
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp)) {
            Text(
                text = SubjectNames.short(lesson.subject),
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (lesson.isCanceled) TextDecoration.LineThrough else null,
            )
            lesson.room?.let {
                Text(it, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = content.copy(alpha = 0.75f))
            }
        }
    }
}
