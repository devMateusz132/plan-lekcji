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
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import pl.planlekcji.R
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.ScheduleCalculator
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.ui.MainActivity
import java.time.LocalDateTime

/** Widget „Teraz”: bieżąca lekcja albo najbliższa, z odliczaniem do dzwonka. */
class NowWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val preloaded = preloadLessons(context)
        provideContent {
            val data = rememberWidgetData(preloaded)
            GlanceTheme {
                NowContent(data.lessons, data.now)
            }
        }
    }

    companion object {
        val SMALL = DpSize(110.dp, 48.dp)
        val LARGE = DpSize(160.dp, 110.dp)
    }
}

class NowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetRefresher.refreshAsync(context)
    }
}

@Composable
private fun NowContent(lessons: List<Lesson>, now: LocalDateTime) {
    val context = LocalContext.current
    val compact = LocalSize.current.height < NowWidget.LARGE.height
    val state = ScheduleCalculator.compute(lessons, now)

    Column(
        verticalAlignment = Alignment.CenterVertically,
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        when (state) {
            is ScheduleState.InLesson -> {
                val lesson = state.lesson
                if (!compact) WidgetLabel(context.getString(R.string.now_label))
                WidgetTitle(lesson.subject, if (compact) 16.sp else 20.sp)
                if (!compact) {
                    WidgetSubtitle(
                        listOfNotNull(
                            roomLabel(context, lesson),
                            "${TimeFormat.time(lesson.start)}–${TimeFormat.time(lesson.end)}",
                        ).joinToString(" · "),
                    )
                    Spacer(GlanceModifier.height(6.dp))
                }
                Countdown(context.getString(R.string.widget_ends_in), lesson.endAt, now)
                if (!compact) {
                    Spacer(GlanceModifier.height(4.dp))
                    WidgetSubtitle(
                        state.next?.let { context.getString(R.string.widget_then, lessonSummary(context, it)) }
                            ?: context.getString(R.string.last_lesson),
                    )
                }
            }

            is ScheduleState.Break -> Upcoming(context.getString(R.string.break_label), state.next, now, compact)

            is ScheduleState.BeforeSchool -> Upcoming(context.getString(R.string.before_school_label), state.next, now, compact)

            is ScheduleState.NoMoreToday -> {
                val next = state.next
                if (!compact) WidgetLabel(context.getString(R.string.no_more_today_label))
                WidgetTitle(next.subject, if (compact) 16.sp else 18.sp)
                val day = if (next.date == now.toLocalDate().plusDays(1)) {
                    context.getString(R.string.tomorrow)
                } else {
                    TimeFormat.dayName(next.date.dayOfWeek).lowercase()
                }
                WidgetSubtitle(
                    listOfNotNull("$day ${TimeFormat.time(next.start)}", roomLabel(context, next)).joinToString(" · "),
                )
            }

            ScheduleState.NothingPlanned -> WidgetTitle(context.getString(R.string.nothing_planned), 16.sp)
        }
    }
}

@Composable
private fun Upcoming(label: String, next: Lesson, now: LocalDateTime, compact: Boolean) {
    val context = LocalContext.current
    if (!compact) WidgetLabel(label)
    WidgetTitle(next.subject, if (compact) 16.sp else 20.sp)
    if (!compact) {
        roomLabel(context, next)?.let { WidgetSubtitle(it) }
        Spacer(GlanceModifier.height(6.dp))
    }
    Countdown(context.getString(R.string.widget_starts_in), next.startAt, now)
}
