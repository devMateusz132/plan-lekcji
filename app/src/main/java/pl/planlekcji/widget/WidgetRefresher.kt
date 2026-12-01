package pl.planlekcji.widget

import android.content.Context
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.domain.ScheduleCalculator
import java.time.LocalDateTime

object WidgetRefresher {

    /** Zmiana tej wartości w stanie widgetu wymusza ponowne narysowanie z aktualną godziną. */
    val LAST_REFRESH = longPreferencesKey("last_refresh")

    private val widgets: List<GlanceAppWidget> get() = listOf(NowWidget(), DayWidget())

    /** Przerysowuje wszystkie widgety i ustawia alarm na najbliższą zmianę stanu. */
    suspend fun refresh(context: Context) {
        val app = context.applicationContext as PlanLekcjiApp
        val manager = GlanceAppWidgetManager(app)
        var anyWidget = false
        for (widget in widgets) {
            for (id in manager.getGlanceIds(widget.javaClass)) {
                anyWidget = true
                updateAppWidgetState(app, id) { it[LAST_REFRESH] = System.currentTimeMillis() }
                widget.update(app, id)
            }
        }

        if (!anyWidget) {
            BellAlarm.cancel(app)
            return
        }
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val lessons = app.repository.getLessons(today, today.plusDays(WINDOW_DAYS))
        val state = ScheduleCalculator.compute(lessons, now)
        BellAlarm.schedule(app, nextRefresh(state.changesAt, now))
    }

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
