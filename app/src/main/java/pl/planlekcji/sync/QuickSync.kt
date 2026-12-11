package pl.planlekcji.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.QuickSyncPlanner
import pl.planlekcji.widget.BellAlarm
import pl.planlekcji.widget.WidgetRefresher
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Alarm na najbliższe szybkie sprawdzenie zmian ([QuickSyncPlanner]). Budzi telefon (RTC_WAKEUP),
 * bo zastępstwo ma przyjść także przy wyłączonym ekranie. Sam alarm tylko zleca pracę
 * WorkManagerowi (z wymaganą siecią) i od razu ustawia kolejny.
 */
object QuickSyncAlarm {
    private const val REQUEST_CODE = 3

    fun reschedule(context: Context, lessons: List<Lesson>, now: LocalDateTime, enabled: Boolean) {
        val next = if (enabled) QuickSyncPlanner.next(lessons, now) else null
        if (next == null) {
            cancel(context)
            return
        }
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = pendingIntent(context)
        if (BellAlarm.canScheduleExact(context)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            // Bez zgody na dokładne alarmy system może przesunąć sprawdzenie o kilka minut.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context))
    }

    /** Po alarmie: zlecenie sprawdzenia i alarm na kolejne. */
    suspend fun onAlarm(context: Context) {
        val app = context.applicationContext as PlanLekcjiApp
        val settings = app.settings.settings.value
        val loggedIn = app.sessionStore.session.value != null
        if (loggedIn && settings.quickSync) SyncScheduler.quickSoon(app)
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val lessons = app.repository.getLessons(today, today.plusDays(WidgetRefresher.WINDOW_DAYS))
        // Kolejny alarm najwcześniej za minutę, żeby nie trafić drugi raz w ten sam termin.
        reschedule(app, lessons, now.plusMinutes(1), loggedIn && settings.quickSync)
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, QuickSyncReceiver::class.java).setAction(QuickSyncReceiver.ACTION_QUICK_SYNC),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

class QuickSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PlanLekcjiApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                QuickSyncAlarm.onAlarm(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_QUICK_SYNC = "pl.planlekcji.action.QUICK_SYNC"
    }
}
