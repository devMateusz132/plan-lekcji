package pl.planlekcji.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.domain.SchoolEvents
import java.time.LocalDateTime
import java.time.ZoneId

/** Przypomnienie dzień przed sprawdzianem lub kartkówką, o 18:00. */
object EventReminders {
    private const val REQUEST_CODE = 4
    private const val PREF_LAST = "last_event_reminder"

    suspend fun reschedule(context: Context, now: LocalDateTime) {
        val app = context.applicationContext as PlanLekcjiApp
        val enabled = app.settings.settings.value.eventReminders && app.sessionStore.session.value != null
        val next = if (enabled) SchoolEvents.nextReminder(app.events.getFrom(now.toLocalDate()), now) else null
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val intent = pendingIntent(context)
        if (next == null) {
            alarmManager.cancel(intent)
            return
        }
        // Godzina nie musi być co do minuty, więc wystarczy alarm niedokładny (bez dodatkowej zgody).
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    suspend fun onAlarm(context: Context) {
        val app = context.applicationContext as PlanLekcjiApp
        val now = LocalDateTime.now()
        if (app.settings.settings.value.eventReminders) {
            val tests = SchoolEvents.dueReminders(app.events.getFrom(now.toLocalDate()), now)
            if (tests.isNotEmpty()) {
                val prefs = app.getSharedPreferences("reminders", Context.MODE_PRIVATE)
                val key = tests.first().date.toString()
                if (prefs.getString(PREF_LAST, null) != key) {
                    Notifications.showEventReminder(app, tests)
                    prefs.edit().putString(PREF_LAST, key).apply()
                }
            }
        }
        reschedule(app, now)
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, EventReminderReceiver::class.java).setAction(EventReminderReceiver.ACTION_EVENT_REMIND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

class EventReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PlanLekcjiApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                EventReminders.onAlarm(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_EVENT_REMIND = "pl.planlekcji.action.EVENT_REMIND"
    }
}
