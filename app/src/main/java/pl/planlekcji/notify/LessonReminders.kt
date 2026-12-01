package pl.planlekcji.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.ReminderPlanner
import pl.planlekcji.widget.BellAlarm
import pl.planlekcji.widget.WidgetRefresher
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Przypomnienia przed lekcją. W odróżnieniu od alarmu widgetu ten alarm budzi telefon
 * (RTC_WAKEUP), bo przypomnienie ma przyjść także przy wyłączonym ekranie.
 */
object LessonReminders {
    private const val REQUEST_CODE = 2
    private const val PREF_LAST = "last_reminded"

    /** Ustawia alarm na najbliższe przypomnienie (albo go kasuje, gdy przypomnienia są wyłączone). */
    fun reschedule(context: Context, lessons: List<Lesson>, now: LocalDateTime, settings: NotificationSettings) {
        val next = if (settings.reminders) ReminderPlanner.next(lessons, now, lead(settings)) else null
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val intent = pendingIntent(context)
        if (next == null) {
            alarmManager.cancel(intent)
            return
        }
        val at = next.startAt.minus(lead(settings)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (BellAlarm.canScheduleExact(context)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    suspend fun onAlarm(context: Context) {
        val app = context.applicationContext as PlanLekcjiApp
        val settings = app.settings.settings.value
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val lessons = app.repository.getLessons(today, today.plusDays(WidgetRefresher.WINDOW_DAYS))
        if (settings.reminders) {
            ReminderPlanner.due(lessons, now, lead(settings))?.let { lesson ->
                val prefs = app.getSharedPreferences("reminders", Context.MODE_PRIVATE)
                val key = ReminderPlanner.key(lesson)
                if (prefs.getString(PREF_LAST, null) != key) {
                    Notifications.showReminder(app, lesson)
                    prefs.edit().putString(PREF_LAST, key).apply()
                }
            }
        }
        reschedule(app, lessons, now, settings)
    }

    private fun lead(settings: NotificationSettings): Duration = Duration.ofMinutes(settings.reminderMinutes.toLong())

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_REMIND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PlanLekcjiApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                LessonReminders.onAlarm(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REMIND = "pl.planlekcji.action.REMIND"
    }
}
