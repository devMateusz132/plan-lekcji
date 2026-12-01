package pl.planlekcji.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Jeden alarm ustawiony na najbliższy dzwonek (albo północ). Po nim [RefreshReceiver]
 * przerysowuje widgety i ustawia kolejny alarm. Alarm jest typu RTC (bez budzenia telefonu):
 * gdy ekran jest wyłączony, system dostarczy go dopiero po wybudzeniu, czyli wtedy,
 * gdy ktoś faktycznie patrzy na widget.
 */
object BellAlarm {
    private const val REQUEST_CODE = 1

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** [liveOnly]: to tylko przesunięcie paska postępu w powiadomieniu, bez przerysowania widgetów. */
    fun schedule(context: Context, at: LocalDateTime, liveOnly: Boolean = false) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        // Pół sekundy zapasu, żeby po alarmie stan był już na pewno „po dzwonku”.
        val triggerAt = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 500
        val intent = pendingIntent(context, liveOnly)
        if (canScheduleExact(context)) {
            alarmManager.setExact(AlarmManager.RTC, triggerAt, intent)
        } else {
            // Bez zgody na dokładne alarmy system może opóźnić odświeżenie o kilka minut.
            alarmManager.set(AlarmManager.RTC, triggerAt, intent)
        }
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context, liveOnly: Boolean = false): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, RefreshReceiver::class.java)
                .setAction(RefreshReceiver.ACTION_REFRESH)
                .putExtra(RefreshReceiver.EXTRA_LIVE_ONLY, liveOnly),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
