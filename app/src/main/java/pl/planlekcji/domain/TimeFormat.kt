package pl.planlekcji.domain

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object TimeFormat {
    private val polish: Locale = Locale.forLanguageTag("pl-PL")
    private val hourMinute: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", polish)
    private val shortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d.MM", polish)

    /** Odliczanie do ekranu aplikacji: „12:05” (min:s) albo „1 h 05 min” przy dłuższych czasach. */
    fun countdown(remaining: Duration): String {
        val totalSeconds = remaining.seconds.coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(polish, "%d h %02d min", hours, minutes)
        } else {
            String.format(polish, "%d:%02d", minutes, seconds)
        }
    }

    /** Krótko, w pełnych minutach zaokrąglonych w górę: „12 min”, „1 h 5 min”. */
    fun minutes(remaining: Duration): String {
        val totalMinutes = (remaining.seconds.coerceAtLeast(0) + 59) / 60
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours == 0L -> "$minutes min"
            minutes == 0L -> "$hours h"
            else -> "$hours h $minutes min"
        }
    }

    fun time(time: LocalTime): String = hourMinute.format(time)

    fun dayName(day: DayOfWeek): String =
        day.getDisplayName(TextStyle.FULL_STANDALONE, polish).replaceFirstChar { it.titlecase(polish) }

    fun dayAndMonth(date: LocalDate): String = dayMonth.format(date)

    /** Krótko: „pon. 24.11”. */
    fun shortDayAndDate(date: LocalDate): String =
        date.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, polish).trimEnd('.') + ". " + shortDate.format(date)

    /**
     * Polska odmiana po liczebniku: 1 → [one], 2–4 / 22–24 → [few], reszta → [many].
     * Liczymy sami, bo zasoby plurals Androida biorą reguły z języka telefonu (np. angielskiego).
     */
    fun <T> polishPlural(n: Int, one: T, few: T, many: T): T = when {
        n == 1 -> one
        n % 10 in 2..4 && n % 100 !in 12..14 -> few
        else -> many
    }

    /**
     * Procent frekwencji: „94,3%”, „100%”. Zaokrąglamy w dół, żeby przy choćby jednej
     * nieobecności nigdy nie wyszło „100%”.
     */
    fun percent(value: Double): String {
        val tenths = kotlin.math.floor(value * 10 + 1e-9).toLong()
        return if (tenths % 10 == 0L) "${tenths / 10}%" else String.format(polish, "%.1f%%", tenths / 10.0)
    }
}
