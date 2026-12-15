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
import androidx.glance.background
import androidx.glance.appwidget.cornerRadius
import androidx.glance.color.ColorProvider
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import pl.planlekcji.domain.WinterSeason
import androidx.glance.unit.ColorProvider
import pl.planlekcji.ui.theme.SubjectPalette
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
fun Countdown(prefix: String?, target: LocalDateTime, now: LocalDateTime, large: Boolean = false) {
    val context = LocalContext.current
    val remainingMillis = Duration.between(now, target).toMillis().coerceAtLeast(0)
    // Napis i czas w jednym widoku (format „Koniec za %s”): osobny Text obok RemoteViews
    // w wierszu przycinał cyfry od dołu na launcherze HyperOS.
    val layout = if (large) R.layout.widget_countdown_large else R.layout.widget_countdown
    val views = RemoteViews(context.packageName, layout).apply {
        setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + remainingMillis, prefix?.let { "$it %s" }, true)
        setChronometerCountDown(R.id.countdown, true)
    }
    // Bez stałej wysokości RemoteViews zajmuje całą resztę widgetu i spycha kolejne wiersze.
    AndroidRemoteViews(views, modifier = GlanceModifier.height(if (large) 44.dp else 30.dp))
}

/** Kolory przedmiotu dla widgetów (osobno dla jasnego i ciemnego motywu). */
fun subjectAccent(subject: String): ColorProvider =
    ColorProvider(day = SubjectPalette.lightColorFor(subject).accent, night = SubjectPalette.darkColorFor(subject).accent)

fun subjectContainer(subject: String): ColorProvider =
    ColorProvider(day = SubjectPalette.lightColorFor(subject).container, night = SubjectPalette.darkColorFor(subject).container)

fun subjectOnContainer(subject: String): ColorProvider =
    ColorProvider(day = SubjectPalette.lightColorFor(subject).onContainer, night = SubjectPalette.darkColorFor(subject).onContainer)

/** Pionowy pasek w kolorze przedmiotu. */
@Composable
fun SubjectBar(subject: String, height: androidx.compose.ui.unit.Dp? = null) {
    Box(
        modifier = GlanceModifier
            .width(5.dp)
            .let { if (height != null) it.height(height) else it.fillMaxHeight() }
            .cornerRadius(3.dp)
            .background(subjectAccent(subject)),
    ) {}
}

/**
 * Zimą (i przy włączonych efektach) na górnej krawędzi widgetu leży czapka śniegu.
 * Widget zaczyna się wtedy kilka dp niżej, a czapka zachodzi na jego krawędź.
 * W najmniejszym rozmiarze miejsca jest za mało, więc widget zostaje bez zmian.
 */
@Composable
fun SnowCapFrame(now: LocalDateTime, content: @Composable () -> Unit) {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val show = app.settings.winterEffects.value &&
        WinterSeason.isActive(now.toLocalDate()) &&
        LocalSize.current.height >= SNOW_CAP_MIN_HEIGHT
    if (!show) {
        content()
        return
    }
    Box(modifier = GlanceModifier.fillMaxSize()) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Spacer(GlanceModifier.height(7.dp))
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) { content() }
        }
        Image(
            provider = ImageProvider(R.drawable.widget_snow_cap),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxWidth().height(8.dp).padding(horizontal = 6.dp),
        )
    }
}

private val SNOW_CAP_MIN_HEIGHT = 80.dp

fun roomLabel(context: Context, lesson: Lesson): String? =
    lesson.room?.let { context.getString(R.string.room, it) }

fun lessonSummary(context: Context, lesson: Lesson): String =
    listOfNotNull(lesson.subject, roomLabel(context, lesson)).joinToString(" · ")
