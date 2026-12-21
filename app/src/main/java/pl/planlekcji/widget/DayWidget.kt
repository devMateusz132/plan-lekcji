package pl.planlekcji.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.domain.HolidayBreak
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LessonStatus
import pl.planlekcji.domain.ScheduleCalculator
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.ui.MainActivity
import pl.planlekcji.ui.holidayTitle
import java.time.LocalDateTime

/**
 * Widget „Dzień”: lekcje dzisiaj, a po ostatniej lekcji — lekcje następnego dnia nauki.
 * Bieżąca lekcja jest podświetlona, odwołane przekreślone, zastępstwa oznaczone.
 */
class DayWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val preloaded = preloadLessons(context)
        provideContent {
            val data = rememberWidgetData(preloaded)
            GlanceTheme {
                SnowCapFrame(data.now) { DayContent(data.lessons, data.now) }
            }
        }
    }
}

class DayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DayWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetRefresher.refreshAsync(context)
    }
}

@Composable
private fun DayContent(lessons: List<Lesson>, now: LocalDateTime) {
    val context = LocalContext.current
    val today = now.toLocalDate()
    val state = ScheduleCalculator.compute(lessons, now)
    val shownDay = if (state is ScheduleState.NoMoreToday) state.next.date else today
    val shownLessons = lessons.filter { it.date == shownDay }
    val current = (state as? ScheduleState.InLesson)?.lesson
    val upcoming = when (state) {
        is ScheduleState.Break -> state.next
        is ScheduleState.BeforeSchool -> state.next
        else -> null
    }

    val dayTitle = when (shownDay) {
        today -> context.getString(R.string.today)
        today.plusDays(1) -> context.getString(R.string.tomorrow).replaceFirstChar { it.uppercase() }
        else -> TimeFormat.dayName(shownDay.dayOfWeek)
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        val loggedIn = (context.applicationContext as PlanLekcjiApp).sessionStore.session.value != null
        val greeting = HolidayBreak.greeting(today)
        if (loggedIn && greeting != null) {
            WidgetLabel(context.getString(R.string.holiday_break))
            WidgetTitle(context.getString(holidayTitle(greeting)), 18.sp)
            WidgetSubtitle(context.getString(R.string.holiday_plan_back, TimeFormat.dayAndMonth(HolidayBreak.BACK_TO_SCHOOL)))
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.padding(horizontal = 4.dp)) {
            WidgetTitle(dayTitle, 16.sp)
            Text(
                text = "  ${TimeFormat.dayAndMonth(shownDay)}",
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.height(8.dp))

        if (!loggedIn) {
            WidgetTitle(context.getString(R.string.widget_login_title), 15.sp)
            WidgetSubtitle(context.getString(R.string.widget_login_subtitle))
        } else if (shownLessons.isEmpty()) {
            WidgetSubtitle(context.getString(R.string.nothing_planned))
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(shownLessons, itemId = { it.date.toEpochDay() * 100_000 + it.number * 1_440L + it.start.toSecondOfDay() / 60 }) { lesson ->
                    Box(modifier = GlanceModifier.padding(bottom = 4.dp)) {
                        LessonItem(lesson, highlighted = lesson == current, upcoming = lesson == upcoming)
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonItem(lesson: Lesson, highlighted: Boolean, upcoming: Boolean) {
    val context = LocalContext.current
    val colors = GlanceTheme.colors
    // Bieżąca lekcja w kolorze swojego przedmiotu; następna oznaczona napisem i pogrubieniem.
    val background = if (highlighted) subjectContainer(lesson.subject) else colors.surfaceVariant
    val textColor = if (highlighted) subjectOnContainer(lesson.subject) else colors.onSurfaceVariant

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(background)
            .cornerRadius(12.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        if (lesson.isCanceled) {
            Box(modifier = GlanceModifier.width(5.dp).height(30.dp).cornerRadius(3.dp).background(colors.outline)) {}
        } else {
            SubjectBar(lesson.subject, height = 30.dp)
        }
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = TimeFormat.time(lesson.start),
            style = TextStyle(color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            modifier = GlanceModifier.width(40.dp),
        )
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = lesson.subject,
                style = TextStyle(
                    color = textColor,
                    fontSize = 14.sp,
                    fontWeight = if (highlighted || upcoming) FontWeight.Bold else FontWeight.Medium,
                    textDecoration = if (lesson.isCanceled) TextDecoration.LineThrough else null,
                ),
                maxLines = 1,
            )
            val details = listOfNotNull(
                if (upcoming) context.getString(R.string.next_label) else null,
                roomLabel(context, lesson),
                when (lesson.status) {
                    LessonStatus.CANCELED -> context.getString(R.string.canceled)
                    LessonStatus.SUBSTITUTION -> context.getString(R.string.substitution)
                    LessonStatus.NORMAL -> null
                },
            )
            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" · "),
                    style = TextStyle(
                        color = when {
                            lesson.status == LessonStatus.CANCELED -> colors.error
                            lesson.status == LessonStatus.SUBSTITUTION -> colors.tertiary
                            upcoming -> colors.primary
                            else -> textColor
                        },
                        fontSize = 12.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}
