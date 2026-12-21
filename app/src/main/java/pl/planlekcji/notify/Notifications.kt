package pl.planlekcji.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.toArgb
import pl.planlekcji.domain.DayProgress
import pl.planlekcji.ui.theme.SubjectPalette
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import pl.planlekcji.R
import pl.planlekcji.domain.AttendanceEntry
import pl.planlekcji.domain.AttendanceKind
import pl.planlekcji.domain.ChangeText
import pl.planlekcji.domain.Grade
import pl.planlekcji.domain.GradeStats
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.SchoolEvent
import pl.planlekcji.domain.ScheduleChange
import pl.planlekcji.domain.ScheduleState
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.ui.MainActivity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object Notifications {
    const val CHANNEL_CHANGES = "changes"
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_LIVE = "live"
    const val CHANNEL_GRADES = "grades"
    const val CHANNEL_EVENTS = "events"
    const val CHANNEL_ATTENDANCE = "attendance"

    private const val ID_CHANGES = 1
    private const val ID_REMINDER = 2
    private const val ID_LIVE = 3
    private const val ID_GRADES = 4
    private const val ID_EVENTS = 5
    private const val ID_EVENT_REMINDER = 6
    private const val ID_ATTENDANCE = 7

    /** Na ile przed pierwszą lekcją pokazać powiadomienie „na żywo”. */
    const val LIVE_BEFORE_SCHOOL_MINUTES = 30L

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_CHANGES, context.getString(R.string.channel_changes), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.channel_changes_description) },
                NotificationChannel(CHANNEL_REMINDERS, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = context.getString(R.string.channel_reminders_description) },
                NotificationChannel(CHANNEL_LIVE, context.getString(R.string.channel_live), NotificationManager.IMPORTANCE_LOW)
                    .apply {
                        description = context.getString(R.string.channel_live_description)
                        setShowBadge(false)
                    },
                NotificationChannel(CHANNEL_GRADES, context.getString(R.string.channel_grades), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.channel_grades_description) },
                NotificationChannel(CHANNEL_EVENTS, context.getString(R.string.channel_events), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.channel_events_description) },
                NotificationChannel(CHANNEL_ATTENDANCE, context.getString(R.string.channel_attendance), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.channel_attendance_description) },
            ),
        )
    }

    /** Nowe oceny po synchronizacji: jedna w tytule, kilka jako lista. Dotknięcie otwiera zakładkę „Oceny”. */
    fun showNewGrades(context: Context, grades: List<Grade>, all: List<Grade>) {
        if (grades.isEmpty() || !canPost(context)) return
        // Poprawa pokazuje się jak w Librusie: „[1 4]”.
        fun shown(grade: Grade): String {
            val improved = GradeStats.improvedBy(grade, all)
            return if (improved.isEmpty()) grade.value else "[" + (improved + grade).joinToString(" ") { it.value } + "]"
        }
        val lines = grades.map { grade ->
            listOfNotNull("${grade.subject}: ${shown(grade)}", grade.category.takeIf { it.isNotBlank() }).joinToString(" · ")
        }
        val title = if (grades.size == 1) {
            val grade = grades.single()
            val improved = GradeStats.improvedBy(grade, all)
            if (improved.isEmpty()) {
                context.getString(R.string.notify_new_grade, grade.value, grade.subject)
            } else {
                context.getString(R.string.notify_improved_grade, improved.last().value, grade.value, grade.subject)
            }
        } else {
            context.getString(
                TimeFormat.polishPlural(grades.size, R.string.notify_new_grades_one, R.string.notify_new_grades_few, R.string.notify_new_grades_many),
                grades.size,
            )
        }
        val text = if (grades.size == 1) grades.single().category.ifBlank { grades.single().subject } else lines.first()
        post(context, ID_GRADES, listNotification(context, CHANNEL_GRADES, title, text, lines, TAB_GRADES))
    }

    /** Nowe wpisy w terminarzu (sprawdziany, kartkówki i inne). */
    fun showNewEvents(context: Context, events: List<SchoolEvent>) {
        if (events.isEmpty() || !canPost(context)) return
        val lines = events.map { eventLine(it) }
        val title = if (events.size == 1) {
            context.getString(R.string.notify_new_event, events.single().categoryLabel)
        } else {
            context.getString(R.string.notify_new_events, events.size)
        }
        post(context, ID_EVENTS, listNotification(context, CHANNEL_EVENTS, title, lines.first(), lines, TAB_EVENTS))
    }

    /** Nowe nieobecności i spóźnienia. Dotknięcie otwiera zakładkę „Frekwencja”. */
    fun showNewAttendance(context: Context, entries: List<AttendanceEntry>) {
        if (entries.isEmpty() || !canPost(context)) return
        fun label(entry: AttendanceEntry) = context.getString(
            if (entry.kind == AttendanceKind.LATE) R.string.notify_new_late else R.string.notify_new_absence,
            entry.subject,
        )
        fun place(entry: AttendanceEntry) =
            TimeFormat.shortDayAndDate(entry.date) + " · " + context.getString(R.string.lesson_no, entry.lessonNo)
        val lines = entries.map { "${label(it)} · ${place(it)}" }
        val single = entries.singleOrNull()
        val title = single?.let(::label) ?: context.getString(R.string.notify_new_attendance, entries.size)
        val text = single?.let(::place) ?: lines.first()
        post(context, ID_ATTENDANCE, listNotification(context, CHANNEL_ATTENDANCE, title, text, lines, TAB_ATTENDANCE))
    }

    /** Wieczorem dzień przed: „Jutro: sprawdzian z matematyki”. */
    fun showEventReminder(context: Context, events: List<SchoolEvent>) {
        if (events.isEmpty() || !canPost(context)) return
        val lines = events.map { event ->
            listOfNotNull(event.categoryLabel, event.subject, event.lessonNo?.let { context.getString(R.string.lesson_no, it) }).joinToString(" · ")
        }
        val title = if (events.size == 1) {
            val event = events.single()
            event.subject?.let { context.getString(R.string.notify_tomorrow_event, event.category, it) }
                ?: context.getString(R.string.notify_tomorrow_event_plain, event.category)
        } else {
            context.getString(R.string.notify_tomorrow_events, events.size)
        }
        val text = events.first().content.ifBlank { lines.first() }
        post(context, ID_EVENT_REMINDER, listNotification(context, CHANNEL_EVENTS, title, text, lines, TAB_EVENTS))
    }

    private fun eventLine(event: SchoolEvent): String =
        listOfNotNull(TimeFormat.shortDayAndDate(event.date), event.categoryLabel, event.subject).joinToString(" · ")

    private fun listNotification(
        context: Context,
        channel: String,
        title: String,
        text: String,
        lines: List<String>,
        tab: String,
    ): android.app.Notification {
        val style = NotificationCompat.InboxStyle().also { inbox -> lines.take(7).forEach(inbox::addLine) }
        if (lines.size > 7) style.setSummaryText("+${lines.size - 7}")
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(style)
            .setContentIntent(openApp(context, tab))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .build()
    }

    /** Zakładka otwierana z powiadomienia (nazwa zakładki w [MainActivity]). */
    const val EXTRA_TAB = "tab"
    const val TAB_GRADES = "GRADES"
    const val TAB_EVENTS = "EVENTS"
    const val TAB_ATTENDANCE = "ATTENDANCE"

    fun canPost(context: Context): Boolean {
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun showChanges(context: Context, changes: List<ScheduleChange>) {
        if (changes.isEmpty() || !canPost(context)) return
        val today = LocalDate.now()
        val lines = changes.map { ChangeText.line(it, today) }
        val style = NotificationCompat.InboxStyle().also { inbox -> lines.take(7).forEach(inbox::addLine) }
        if (lines.size > 7) style.setSummaryText("+${lines.size - 7}")
        val notification = NotificationCompat.Builder(context, CHANNEL_CHANGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(ChangeText.title(changes.size))
            .setContentText(lines.first())
            .setStyle(style)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .build()
        post(context, ID_CHANGES, notification)
    }

    fun showReminder(context: Context, lesson: Lesson) {
        if (!canPost(context)) return
        val startsAt = lesson.startAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val room = lesson.room?.let { context.getString(R.string.room, it) }
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(listOfNotNull(lesson.subject, room).joinToString(" · "))
            .setContentText(
                listOfNotNull(context.getString(R.string.live_starts, TimeFormat.time(lesson.start)), lesson.teacher)
                    .joinToString(" · "),
            )
            .setWhen(startsAt)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter((startsAt - System.currentTimeMillis()).coerceAtLeast(60_000))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        post(context, ID_REMINDER, notification)
    }

    /**
     * Powiadomienie „na żywo”: bieżąca lekcja albo najbliższa (na przerwie i tuż przed lekcjami)
     * z systemowym odliczaniem do dzwonka. Poza lekcjami znika.
     */
    /**
     * Zwraca true, gdy powiadomienie jest widoczne — wtedy pasek dnia trzeba co chwilę
     * przesuwać (odliczanie w chipie i powiadomieniu tyka samo).
     */
    fun updateLive(
        context: Context,
        enabled: Boolean,
        state: ScheduleState,
        now: LocalDateTime,
        lessons: List<Lesson>,
    ): Boolean {
        val content = if (enabled && canPost(context)) liveContent(context, state, now) else null
        if (content == null) {
            NotificationManagerCompat.from(context).cancel(ID_LIVE)
            return false
        }
        val (title, text, target) = content
        val targetMillis = target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val progress = DayProgress.of(lessons, now)

        val notification = if (Build.VERSION.SDK_INT >= 36) {
            liveUpdate(context, title, text, targetMillis, progress)
        } else {
            NotificationCompat.Builder(context, CHANNEL_LIVE)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setWhen(targetMillis)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .apply { progress?.let { setProgress(it.totalMinutes, it.elapsedMinutes, false) } }
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(openApp(context))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build()
        }
        post(context, ID_LIVE, notification)
        return true
    }

    /**
     * Android 16 Live Update: pasek całego dnia (lekcje w kolorach przedmiotów, przerwy szare)
     * i prośba o „promocję” — chip z odliczaniem na pasku stanu, na HyperOS 3.1 Super Island.
     * Użytkownik może to wyłączyć w ustawieniach powiadomień; wtedy zostaje zwykłe powiadomienie.
     */
    @RequiresApi(36)
    private fun liveUpdate(
        context: Context,
        title: String,
        text: String,
        targetMillis: Long,
        progress: DayProgress?,
    ): android.app.Notification {
        val style = android.app.Notification.ProgressStyle().setStyledByProgress(true)
        if (progress != null) {
            style.setProgressSegments(
                progress.segments.map { segment ->
                    android.app.Notification.ProgressStyle.Segment(segment.minutes).setColor(
                        segment.lesson?.let { SubjectPalette.lightColorFor(it.subject).accent.toArgb() } ?: BREAK_COLOR,
                    )
                },
            )
            style.setProgress(progress.elapsedMinutes)
        } else {
            style.setProgressIndeterminate(true)
        }
        return android.app.Notification.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setWhen(targetMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(context))
            .setVisibility(android.app.Notification.VISIBILITY_PUBLIC)
            .setCategory(android.app.Notification.CATEGORY_PROGRESS)
            .setStyle(style)
            .addExtras(Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
            .build()
    }

    /** Klucz `Notification.EXTRA_REQUEST_PROMOTED_ONGOING` (Android 16). */
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    private val BREAK_COLOR = android.graphics.Color.rgb(0xB4, 0xB2, 0xA9)

    /** Kiedy (w stanie „przed lekcjami”) powinno się pojawić powiadomienie na żywo. */
    fun liveStartsAt(state: ScheduleState): LocalDateTime? =
        (state as? ScheduleState.BeforeSchool)?.next?.startAt?.minusMinutes(LIVE_BEFORE_SCHOOL_MINUTES)

    private fun liveContent(context: Context, state: ScheduleState, now: LocalDateTime): Triple<String, String, LocalDateTime>? {
        fun summary(lesson: Lesson) = listOfNotNull(lesson.subject, lesson.room?.let { context.getString(R.string.room, it) })
            .joinToString(" · ")
        return when (state) {
            is ScheduleState.InLesson -> Triple(
                summary(state.lesson),
                context.getString(R.string.live_until, TimeFormat.time(state.lesson.end)) +
                    (state.next?.let { " · " + context.getString(R.string.widget_then, summary(it)) } ?: ""),
                state.lesson.endAt,
            )
            is ScheduleState.Break -> Triple(
                context.getString(R.string.live_break, summary(state.next)),
                context.getString(R.string.live_starts, TimeFormat.time(state.next.start)),
                state.next.startAt,
            )
            is ScheduleState.BeforeSchool -> {
                val showFrom = liveStartsAt(state) ?: return null
                if (now.isBefore(showFrom)) return null
                Triple(
                    summary(state.next),
                    context.getString(R.string.live_starts, TimeFormat.time(state.next.start)),
                    state.next.startAt,
                )
            }
            else -> null
        }
    }

    private fun openApp(context: Context, tab: String? = null): PendingIntent =
        PendingIntent.getActivity(
            context,
            // Osobny kod dla każdej zakładki, żeby powiadomienia nie podmieniały sobie celu.
            tab?.hashCode() ?: 0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .apply { tab?.let { putExtra(EXTRA_TAB, it) } },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    @Suppress("MissingPermission") // sprawdzane w canPost()
    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        if (!canPost(context)) return
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
