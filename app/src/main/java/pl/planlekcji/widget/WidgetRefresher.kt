package pl.planlekcji.widget

import android.content.Context
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.domain.ScheduleCalculator
import pl.planlekcji.notify.EventReminders
import pl.planlekcji.notify.LessonReminders
import pl.planlekcji.notify.Notifications
import pl.planlekcji.sync.QuickSyncAlarm
import java.time.LocalDateTime

object WidgetRefresher {

    /** Zmiana tej wartości w stanie widgetu wymusza ponowne narysowanie z aktualną godziną. */
    val LAST_REFRESH = longPreferencesKey("last_refresh")

    private val widgets: List<GlanceAppWidget> get() = listOf(NowWidget(), DayWidget())

    /**
     * „Tyknięcie” planu: przerysowuje widgety, aktualizuje powiadomienie na żywo, ustawia
     * przypomnienie o następnej lekcji i alarm na najbliższą zmianę stanu (dzwonek albo północ).
     * Wołane po każdym dzwonku, po synchronizacji, po otwarciu aplikacji i po zmianie ustawień.
     */
    suspend fun refresh(context: Context, liveOnly: Boolean = false) {
        val app = context.applicationContext as PlanLekcjiApp
        val manager = GlanceAppWidgetManager(app)
        var anyWidget = false
        for (widget in widgets) {
            for (id in manager.getGlanceIds(widget.javaClass)) {
                anyWidget = true
                // Tyknięcie samego paska postępu nie zmienia stanu — widgetów nie przerysowujemy.
                if (!liveOnly) {
                    updateAppWidgetState(app, id) { it[LAST_REFRESH] = System.currentTimeMillis() }
                    widget.update(app, id)
                }
            }
        }

        val settings = app.settings.settings.value
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val lessons = app.repository.getLessons(today, today.plusDays(WINDOW_DAYS))
        val state = ScheduleCalculator.compute(lessons, now)

        val liveShown = Notifications.updateLive(app, settings.live, state, now, lessons)
        if (!liveOnly) {
            LessonReminders.reschedule(app, lessons, now, settings)
            // Szybkie sprawdzanie zmian i przypomnienia o sprawdzianach zależą od planu, więc tu też.
            val loggedIn = app.sessionStore.session.value != null
            QuickSyncAlarm.reschedule(app, lessons, now, enabled = loggedIn && settings.quickSync)
            EventReminders.reschedule(app, now)
        }

        if (!anyWidget && !settings.live) {
            BellAlarm.cancel(app)
            return
        }
        var next = nextRefresh(state.changesAt, now)
        if (settings.live) {
            // Powiadomienie na żywo pojawia się pół godziny przed pierwszą lekcją.
            Notifications.liveStartsAt(state)?.takeIf { it.isAfter(now) }?.let { next = minOf(next, it) }
        }
        // Gdy widać powiadomienie na żywo, pasek dnia przesuwamy co LIVE_TICK_MINUTES minut.
        val tick = now.plusMinutes(LIVE_TICK_MINUTES)
        if (liveShown && tick.isBefore(next)) {
            BellAlarm.schedule(app, tick, liveOnly = true)
        } else {
            BellAlarm.schedule(app, next, liveOnly = false)
        }
    }

    private const val LIVE_TICK_MINUTES = 2L

    fun refreshAsync(context: Context) {
        val app = context.applicationContext as PlanLekcjiApp
        app.appScope.launch { refresh(app) }
    }

    suspend fun hasWidgets(context: Context): Boolean {
        val manager = GlanceAppWidgetManager(context)
        return widgets.any { manager.getGlanceIds(it.javaClass).isNotEmpty() }
    }

    /** Najbliższy dzwonek, ale nie później niż o północy (wtedy „jutro” staje się „dziś”). */
    fun nextRefresh(changesAt: LocalDateTime?, now: LocalDateTime): LocalDateTime {
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay()
        return if (changesAt == null) midnight else minOf(changesAt, midnight)
    }

    /** Ile dni naprzód widgety wczytują, żeby znaleźć następną lekcję (np. po feriach). */
    const val WINDOW_DAYS = 14L
}
