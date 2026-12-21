package pl.planlekcji.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.domain.HolidayBreak
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.ScheduleCalculator
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.ui.MainActivity
import pl.planlekcji.ui.holidayTitle
import java.time.LocalDateTime

/** Widget „Teraz”: bieżąca lekcja albo najbliższa, z odliczaniem do dzwonka. */
class NowWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, LARGE, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val preloaded = preloadLessons(context)
        provideContent {
            val data = rememberWidgetData(preloaded)
            GlanceTheme {
                SnowCapFrame(data.now) { NowContent(data.lessons, data.now) }
            }
        }
    }

    companion object {
        val SMALL = DpSize(110.dp, 48.dp)
        val LARGE = DpSize(160.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
    }
}

class NowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetRefresher.refreshAsync(context)
    }
}

/** Co pokazać: przedmiot, nagłówek, podpis i do kiedy odliczać (null = bez odliczania). */
private data class NowView(
    val lesson: Lesson?,
    val label: String,
    val title: String,
    val subtitle: String?,
    val countdownTo: LocalDateTime?,
    val countdownPrefix: String,
)

@Composable
private fun NowContent(lessons: List<Lesson>, now: LocalDateTime) {
    val context = LocalContext.current
    val size = LocalSize.current
    val compact = size.height < NowWidget.LARGE.height
    val wide = size.width >= NowWidget.WIDE.width
    val loggedIn = (context.applicationContext as PlanLekcjiApp).sessionStore.session.value != null
    val greeting = HolidayBreak.greeting(now.toLocalDate())
    val view = if (loggedIn && greeting != null) {
        NowView(
            lesson = null,
            label = context.getString(R.string.holiday_break),
            title = context.getString(holidayTitle(greeting)),
            subtitle = context.getString(R.string.holiday_plan_back, TimeFormat.dayAndMonth(HolidayBreak.BACK_TO_SCHOOL)),
            countdownTo = null,
            countdownPrefix = "",
        )
    } else if (loggedIn) {
        describe(context, ScheduleCalculator.compute(lessons, now), now)
    } else {
        NowView(
            lesson = null,
            label = context.getString(R.string.app_title),
            title = context.getString(R.string.widget_login_title),
            subtitle = context.getString(R.string.widget_login_subtitle),
            countdownTo = null,
            countdownPrefix = "",
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(22.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        view.lesson?.let {
            SubjectBar(it.subject)
            Spacer(GlanceModifier.width(12.dp))
        }
        Column(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.defaultWeight()) {
            if (!compact) WidgetLabel(view.label)
            WidgetTitle(view.title, if (compact) 16.sp else 19.sp)
            if (!compact) view.subtitle?.let { WidgetSubtitle(it) }
            if (!wide && view.countdownTo != null) {
                if (!compact) Spacer(GlanceModifier.height(4.dp))
                Countdown(view.countdownPrefix, view.countdownTo, now)
            }
        }
        if (wide && view.countdownTo != null) {
            Spacer(GlanceModifier.width(8.dp))
            Countdown(prefix = null, target = view.countdownTo, now = now, large = true)
        }
    }
}

private fun describe(context: Context, state: ScheduleState, now: LocalDateTime): NowView {
    fun room(lesson: Lesson) = roomLabel(context, lesson)
    return when (state) {
        is ScheduleState.InLesson -> NowView(
            lesson = state.lesson,
            label = context.getString(R.string.hero_now, state.lesson.number),
            title = state.lesson.subject,
            subtitle = listOfNotNull(
                room(state.lesson),
                state.next?.let { context.getString(R.string.hero_then, it.subject) } ?: context.getString(R.string.hero_last),
            ).joinToString(" · "),
            countdownTo = state.lesson.endAt,
            countdownPrefix = context.getString(R.string.widget_ends_in),
        )
        is ScheduleState.Break -> NowView(
            lesson = state.next,
            label = context.getString(R.string.break_label),
            title = state.next.subject,
            subtitle = listOfNotNull(room(state.next), context.getString(R.string.live_starts, TimeFormat.time(state.next.start)))
                .joinToString(" · "),
            countdownTo = state.next.startAt,
            countdownPrefix = context.getString(R.string.widget_starts_in),
        )
        is ScheduleState.BeforeSchool -> NowView(
            lesson = state.next,
            label = context.getString(R.string.before_school_label),
            title = state.next.subject,
            subtitle = listOfNotNull(room(state.next), context.getString(R.string.live_starts, TimeFormat.time(state.next.start)))
                .joinToString(" · "),
            countdownTo = state.next.startAt,
            countdownPrefix = context.getString(R.string.widget_starts_in),
        )
        is ScheduleState.NoMoreToday -> {
            val next = state.next
            val day = if (next.date == now.toLocalDate().plusDays(1)) {
                context.getString(R.string.tomorrow)
            } else {
                TimeFormat.dayName(next.date.dayOfWeek).lowercase()
            }
            NowView(
                lesson = next,
                label = context.getString(R.string.hero_free),
                title = next.subject,
                subtitle = listOfNotNull("$day ${TimeFormat.time(next.start)}", room(next)).joinToString(" · "),
                countdownTo = null,
                countdownPrefix = "",
            )
        }
        ScheduleState.NothingPlanned -> NowView(
            lesson = null,
            label = context.getString(R.string.hero_free),
            title = context.getString(R.string.nothing_planned),
            subtitle = null,
            countdownTo = null,
            countdownPrefix = "",
        )
    }
}
