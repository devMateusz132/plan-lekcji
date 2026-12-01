package pl.planlekcji.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LessonStatus
import pl.planlekcji.domain.ReminderPlanner
import pl.planlekcji.domain.SampleSchedule
import pl.planlekcji.domain.ScheduleDiff
import pl.planlekcji.notify.Notifications
import pl.planlekcji.widget.WidgetRefresher
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Tylko w wersji debug — testy przez adb bez czekania do rana:
 *
 *   DEMO          krótkie lekcje na dziś zaczynające się „teraz” (odliczanie, dzwonki)
 *   RESET         z powrotem prawdziwy plan (Librus) albo przykładowy (bez logowania)
 *   NOTIFY_CHANGE powiadomienie o udawanych zmianach w trzech najbliższych lekcjach
 *   REMIND        przypomnienie o najbliższej lekcji od razu
 *
 *   adb shell am broadcast -a pl.planlekcji.debug.<AKCJA> -n pl.planlekcji/.debug.DemoReceiver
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
                        if (app.sessionStore.session.value != null) {
                            // Zalogowany: kasujemy testowe lekcje i pobieramy prawdziwy plan
                            // (pusta baza → synchronizacja nie zgłosi tego jako zmian).
                            app.repository.clearAll()
                            app.librusSync.sync()
                        } else {
                            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                            app.repository.replaceLessons(monday, monday.plusDays(13), SampleSchedule.forWeeks(monday, 2))
                        }
                    }
                    ACTION_NOTIFY_CHANGE -> {
                        // Udawana zmiana (baza bez zmian): przez tę samą ścieżkę co po synchronizacji.
                        val lessons = app.repository.getLessons(today, today.plusDays(7))
                        Notifications.showChanges(app, ScheduleDiff.compute(lessons, fakeChanges(lessons, now), now))
                    }
                    ACTION_REMIND -> {
                        val lessons = app.repository.getLessons(today, today.plusDays(7))
                        ReminderPlanner.next(lessons, now, Duration.ZERO)?.let { Notifications.showReminder(app, it) }
                    }
                }
                WidgetRefresher.refresh(app)
            } finally {
                pending.finish()
            }
        }
    }

    /** Trzy najbliższe lekcje: pierwsza odwołana, druga w innej sali, trzecia z zastępstwem. */
    private fun fakeChanges(lessons: List<Lesson>, now: LocalDateTime): List<Lesson> {
        val upcoming = lessons.filter { !it.isCanceled && it.startAt.isAfter(now) }.sortedBy { it.startAt }.take(3)
        return lessons.map { lesson ->
            when (lesson) {
                upcoming.getOrNull(0) -> lesson.copy(status = LessonStatus.CANCELED)
                upcoming.getOrNull(1) -> lesson.copy(room = "S-1")
                upcoming.getOrNull(2) -> lesson.copy(subject = "Zastępstwo testowe", teacher = "Test", status = LessonStatus.SUBSTITUTION)
                else -> lesson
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
        const val ACTION_NOTIFY_CHANGE = "pl.planlekcji.debug.NOTIFY_CHANGE"
        const val ACTION_REMIND = "pl.planlekcji.debug.REMIND"
    }
}
