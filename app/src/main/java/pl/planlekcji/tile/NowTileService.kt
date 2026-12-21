package pl.planlekcji.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.domain.HolidayBreak
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.ScheduleCalculator
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.ui.MainActivity
import pl.planlekcji.ui.holidayTitle
import pl.planlekcji.widget.WidgetRefresher
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Kafelek w szybkich ustawieniach: bieżąca lekcja (albo najbliższa) i sala.
 * Odświeża się przy każdym otwarciu panelu, więc nie zużywa baterii w tle.
 * Dotknięcie otwiera aplikację.
 */
class NowTileService : TileService() {
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        tileScope.launch { update() }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private suspend fun update() {
        val app = applicationContext as PlanLekcjiApp
        val greeting = HolidayBreak.greeting(LocalDate.now())
        val content = if (app.sessionStore.session.value == null) {
            Content(getString(R.string.app_title), getString(R.string.widget_login_title), active = false)
        } else if (greeting != null) {
            Content(getString(R.string.app_title), getString(holidayTitle(greeting)), active = false)
        } else {
            val now = LocalDateTime.now()
            val today = now.toLocalDate()
            val lessons = app.repository.getLessons(today, today.plusDays(WidgetRefresher.WINDOW_DAYS))
            content(ScheduleCalculator.compute(lessons, now), now)
        }
        val tile = qsTile ?: return
        tile.label = content.label
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = content.subtitle
        tile.contentDescription = listOfNotNull(content.label, content.subtitle).joinToString(", ")
        tile.state = if (content.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    private data class Content(val label: String, val subtitle: String?, val active: Boolean)

    private fun room(lesson: Lesson): String? = lesson.room?.let { getString(R.string.room, it) }

    private fun content(state: ScheduleState, now: LocalDateTime): Content = when (state) {
        is ScheduleState.InLesson -> Content(
            state.lesson.subject,
            listOfNotNull(getString(R.string.live_until, TimeFormat.time(state.lesson.end)), room(state.lesson)).joinToString(" · "),
            active = true,
        )
        is ScheduleState.Break -> Content(
            state.next.subject,
            listOfNotNull(getString(R.string.tile_from, TimeFormat.time(state.next.start)), room(state.next)).joinToString(" · "),
            active = true,
        )
        is ScheduleState.BeforeSchool -> Content(
            state.next.subject,
            listOfNotNull(getString(R.string.tile_from, TimeFormat.time(state.next.start)), room(state.next)).joinToString(" · "),
            active = true,
        )
        is ScheduleState.NoMoreToday -> {
            val day = if (state.next.date == now.toLocalDate().plusDays(1)) {
                getString(R.string.tomorrow)
            } else {
                TimeFormat.dayName(state.next.date.dayOfWeek).lowercase()
            }
            Content(
                getString(R.string.hero_free),
                getString(R.string.tile_next_day, day, TimeFormat.time(state.next.start), state.next.subject),
                active = false,
            )
        }
        ScheduleState.NothingPlanned -> Content(getString(R.string.app_title), getString(R.string.nothing_planned), active = false)
    }
}
