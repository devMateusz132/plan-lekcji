package pl.planlekcji.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.SampleSchedule
import pl.planlekcji.widget.WidgetRefresher
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Tylko w wersji debug: podstawia na dziś krótkie lekcje zaczynające się „teraz”,
 * żeby zobaczyć odliczanie i przełączanie widgetu na dzwonku bez czekania do rana.
 *
 *   adb shell am broadcast -a pl.planlekcji.debug.DEMO -n pl.planlekcji/.debug.DemoReceiver
 *   adb shell am broadcast -a pl.planlekcji.debug.RESET -n pl.planlekcji/.debug.DemoReceiver
 */
class DemoReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PlanLekcjiApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                val now = LocalDateTime.now()
                val today = now.toLocalDate()
                when (intent.action) {
                    ACTION_DEMO -> app.repository.replaceLessons(today, today, demoLessons(now))
                    ACTION_RESET -> {
                        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        app.repository.replaceLessons(monday, monday.plusDays(13), SampleSchedule.forWeeks(monday, 2))
                    }
                }
                WidgetRefresher.refresh(app)
            } finally {
                pending.finish()
            }
        }
    }

    /** Lekcja 3 min (już trwa), przerwa 1 min, lekcja 3 min, przerwa 1 min, lekcja 3 min. */
    private fun demoLessons(now: LocalDateTime): List<Lesson> {
        val first = now.truncatedTo(ChronoUnit.MINUTES)
        return listOf("Matematyka" to "21", "Fizyka" to "104", "Historia" to "12").mapIndexed { i, (subject, room) ->
            val start = first.plusMinutes(i * 4L)
            Lesson(
                date = now.toLocalDate(),
                number = i + 1,
                start = start.toLocalTime(),
                end = start.plusMinutes(3).toLocalTime(),
                subject = subject,
                room = room,
                teacher = "Test",
            )
        }
    }

    companion object {
        const val ACTION_DEMO = "pl.planlekcji.debug.DEMO"
        const val ACTION_RESET = "pl.planlekcji.debug.RESET"
    }
}
