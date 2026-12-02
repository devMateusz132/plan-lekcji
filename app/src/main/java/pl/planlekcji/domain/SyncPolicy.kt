package pl.planlekcji.domain

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime

/**
 * Kiedy synchronizować z Librusem w tle. Zadanie w tle budzi się co godzinę, ale łączy się
 * z Librusem tylko wtedy, gdy to ma sens:
 * - w nocy (22:00–6:00) wcale,
 * - w dni szkolne 6:00–17:00 (zastępstwa, odwołane lekcje) plan co ~godzinę, frekwencja co ~2 h,
 * - poza tym plan co ~3 h, frekwencja co ~6 h.
 * Wejście do aplikacji i zakładka „Frekwencja” odświeżają niezależnie od tego.
 */
object SyncPolicy {
    private val SLACK: Duration = Duration.ofMinutes(10) // zadanie WorkManagera nie budzi się co do minuty

    fun isQuietHours(now: LocalDateTime): Boolean = now.hour >= 22 || now.hour < 6

    fun isSchoolTime(now: LocalDateTime): Boolean =
        now.dayOfWeek != DayOfWeek.SATURDAY && now.dayOfWeek != DayOfWeek.SUNDAY && now.hour in 6 until 17

    fun timetableDue(now: LocalDateTime, sinceLast: Duration?): Boolean =
        due(now, sinceLast, school = Duration.ofHours(1), other = Duration.ofHours(3))

    fun attendanceDue(now: LocalDateTime, sinceLast: Duration?): Boolean =
        due(now, sinceLast, school = Duration.ofHours(2), other = Duration.ofHours(6))

    private fun due(now: LocalDateTime, sinceLast: Duration?, school: Duration, other: Duration): Boolean {
        if (isQuietHours(now)) return false
        if (sinceLast == null) return true
        val interval = if (isSchoolTime(now)) school else other
        return sinceLast >= interval - SLACK
    }
}
