package pl.planlekcji.widget

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.currentState
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.layout.height
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.domain.Lesson
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** Lekcje wczytane przed narysowaniem widgetu, żeby nie mignął pusty stan. */
suspend fun preloadLessons(context: Context): Pair<LocalDate, List<Lesson>> {
    val app = context.applicationContext as PlanLekcjiApp
    val today = LocalDate.now()
    return today to app.repository.getLessons(today, today.plusDays(WidgetRefresher.WINDOW_DAYS))
}

class WidgetData(val now: LocalDateTime, val lessons: List<Lesson>)

/**
 * Aktualna godzina i lekcje dla widgetu. Godzina jest odczytywana na nowo przy każdym
 * [WidgetRefresher.refresh] (zmienia się wtedy [WidgetRefresher.LAST_REFRESH]),
 * a lekcje odświeżają się same, gdy zmieni się baza.
 */
@Composable
fun rememberWidgetData(preloaded: Pair<LocalDate, List<Lesson>>): WidgetData {
    val context = LocalContext.current
    val refreshedAt = currentState(WidgetRefresher.LAST_REFRESH)
    val now = remember(refreshedAt) { LocalDateTime.now() }
    val today = now.toLocalDate()
    val repository = (context.applicationContext as PlanLekcjiApp).repository
    val initial = if (preloaded.first == today) preloaded.second else emptyList()
    val lessons by remember(today) {
        repository.observeLessons(today, today.plusDays(WidgetRefresher.WINDOW_DAYS))
    }.collectAsState(initial)
    return WidgetData(now, lessons)
}

@Composable
fun WidgetLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
        maxLines = 1,
    )
}

@Composable
fun WidgetTitle(text: String, size: TextUnit = 18.sp) {
    Text(
        text = text,
        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = size, fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
}

@Composable
fun WidgetSubtitle(text: String) {
    Text(
        text = text,
        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
        maxLines = 1,
    )
}

/**
 * Odliczanie tykające co sekundę bez udziału aplikacji: systemowy Chronometer
 * w trybie odliczania, osadzony w widgecie jako RemoteViews.
 */
@Composable
fun Countdown(prefix: String, target: LocalDateTime, now: LocalDateTime) {
    val context = LocalContext.current
    val remainingMillis = Duration.between(now, target).toMillis().coerceAtLeast(0)
    // Napis i czas w jednym widoku (format „Koniec za %s”): osobny Text obok RemoteViews
    // w wierszu przycinał cyfry od dołu na launcherze HyperOS.
    val views = RemoteViews(context.packageName, R.layout.widget_countdown).apply {
        setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + remainingMillis, "$prefix %s", true)
        setChronometerCountDown(R.id.countdown, true)
    }
    // Bez stałej wysokości RemoteViews zajmuje całą resztę widgetu i spycha kolejne wiersze.
    AndroidRemoteViews(views, modifier = GlanceModifier.height(30.dp))
}

fun roomLabel(context: Context, lesson: Lesson): String? =
    lesson.room?.let { context.getString(R.string.room, it) }

fun lessonSummary(context: Context, lesson: Lesson): String =
    listOfNotNull(lesson.subject, roomLabel(context, lesson)).joinToString(" · ")
