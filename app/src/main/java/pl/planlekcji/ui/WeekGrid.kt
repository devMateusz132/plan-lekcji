package pl.planlekcji.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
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

/**
 * Tydzień w poziomie: tabela wypełnia cały ekran. Wysokość wiersza dopasowuje się tak,
 * żeby wszystkie lekcje zmieściły się bez przewijania (przy bardzo długim dniu — przewijanie).
 * Pełne nazwy przedmiotów, godziny lekcji w lewej kolumnie, dzisiejsza kolumna lekko podświetlona.
 */
@Composable
fun WeekGridLandscape(
    weekStart: LocalDate,
    lessons: List<Lesson>,
    today: LocalDate,
    currentLesson: Lesson?,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val days = (0L..6L).map { weekStart.plusDays(it) }.filter { date ->
        date.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) || lessons.any { it.date == date }
    }
    val numbers = lessons.map { it.number }.distinct().sorted()
    val colors = MaterialTheme.colorScheme
    val todayTint = colors.primary.copy(alpha = 0.07f)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Na telefonie w poziomie wysokości jest mało (8–9 lekcji na ~280 dp), więc wszystko jest ciasne:
        // niski nagłówek dni, wiersze od 24 dp, nazwy w dwóch liniach mniejszą czcionką.
        val headerHeight = 22.dp
        val gap = 2.dp
        val fitted = (maxHeight - headerHeight - gap * numbers.size) / numbers.size.coerceAtLeast(1)
        val rowHeight = fitted.coerceIn(24.dp, 76.dp)
        val scrollable = fitted < 24.dp
        val roomy = rowHeight >= 46.dp
        val nameLines = if (rowHeight >= 27.dp) 2 else 1
        val stackedNumber = rowHeight >= 34.dp

        Column(
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (scrollable) Modifier.snowScroll().verticalScroll(rememberScrollState()) else Modifier),
        ) {
            Row(modifier = Modifier.fillMaxWidth().height(headerHeight)) {
                Box(Modifier.width(landscapeNumberColumn))
                days.forEach { date ->
                    val isToday = date == today
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if (isToday) todayTint else Color.Transparent, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                            .clickable { onOpenDay(date) },
                    ) {
                        Text(
                            "${TimeFormat.dayName(date.dayOfWeek)} ",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isToday) colors.primary else colors.onSurfaceVariant,
                            fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                        Text(
                            date.dayOfMonth.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isToday) colors.primary else colors.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            numbers.forEach { number ->
                Row(modifier = Modifier.fillMaxWidth().height(rowHeight)) {
                    val sample = lessons.firstOrNull { it.number == number }
                    val time = sample?.let {
                        if (roomy) "${TimeFormat.time(it.start)}–${TimeFormat.time(it.end)}" else TimeFormat.time(it.start)
                    }
                    if (stackedNumber) {
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.width(landscapeNumberColumn).fillMaxHeight().padding(end = 8.dp),
                        ) {
                            Text(number.toString(), style = MaterialTheme.typography.titleSmall, color = colors.primary)
                            time?.let { Text(it, fontSize = 10.sp, lineHeight = 12.sp, color = colors.onSurfaceVariant, maxLines = 1) }
                        }
                    } else {
                        // Niski wiersz: numer i godzina obok siebie.
                        Row(
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.width(landscapeNumberColumn).fillMaxHeight().padding(end = 8.dp),
                        ) {
                            time?.let { Text("$it ", fontSize = 10.sp, color = colors.onSurfaceVariant, maxLines = 1) }
                            Text(number.toString(), style = MaterialTheme.typography.titleSmall, color = colors.primary)
                        }
                    }
                    days.forEach { date ->
                        val entries = lessons.filter { it.date == date && it.number == number }
                        val main = entries.firstOrNull { !it.isCanceled } ?: entries.firstOrNull()
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(if (date == today) todayTint else Color.Transparent)
                                .padding(horizontal = 2.dp, vertical = 1.dp),
                        ) {
                            if (main != null) {
                                WeekCell(
                                    main,
                                    isCurrent = main == currentLesson,
                                    fullName = true,
                                    roomy = roomy,
                                    fillHeight = true,
                                    nameLines = nameLines,
                                ) {
                                    onOpenDay(date)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val landscapeNumberColumn = 64.dp

@Composable
private fun WeekCell(
    lesson: Lesson,
    isCurrent: Boolean,
    fullName: Boolean = false,
    roomy: Boolean = true,
    fillHeight: Boolean = false,
    nameLines: Int = 2,
    onClick: () -> Unit,
) {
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
        modifier = Modifier.fillMaxWidth().then(if (fillHeight) Modifier.fillMaxHeight() else Modifier),
    ) {
        val name = if (fullName) lesson.subject else SubjectNames.short(lesson.subject)
        val decoration = if (lesson.isCanceled) TextDecoration.LineThrough else null
        val weight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
        if (fullName && !roomy) {
            // Niski wiersz w poziomie: nazwa w 1–2 liniach mniejszą czcionką, sala z prawej.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                Text(
                    name,
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    fontWeight = weight,
                    maxLines = nameLines,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = decoration,
                    modifier = Modifier.weight(1f, fill = false),
                )
                lesson.room?.let {
                    Text("  $it", fontSize = 10.sp, maxLines = 1, color = content.copy(alpha = 0.75f))
                }
            }
        } else {
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = if (fullName) 6.dp else 4.dp, vertical = 3.dp),
            ) {
                Text(
                    text = name,
                    fontSize = if (fullName) 12.sp else 11.sp,
                    lineHeight = if (fullName) 14.sp else 13.sp,
                    fontWeight = weight,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = decoration,
                )
                lesson.room?.let {
                    Text(it, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = content.copy(alpha = 0.75f))
                }
            }
        }
    }
}
