package pl.planlekcji.domain

import java.time.LocalDate

/** Rodzaj wpisu frekwencji — według „typu standardowego” Librusa (szkoła może mieć własne nazwy). */
enum class AttendanceKind {
    /** ob — obecność (także własne typy szkoły liczone jako obecność, np. wycieczka). */
    PRESENT,

    /** sp — spóźnienie (liczy się jako obecność). */
    LATE,

    /** nb — nieobecność nieusprawiedliwiona. */
    ABSENT,

    /** u — nieobecność usprawiedliwiona. */
    EXCUSED,

    /** zw — zwolnienie (nie obniża frekwencji). */
    RELEASED,
    ;

    val isAbsence: Boolean get() = this == ABSENT || this == EXCUSED
}

/** Jeden wpis frekwencji: jedna lekcja jednego dnia. */
data class AttendanceEntry(
    val id: String,
    val date: LocalDate,
    val lessonNo: Int,
    val subject: String,
    val kind: AttendanceKind,
    /** Skrót typu z Librusa, np. „nb”, „u”, „sp”. */
    val short: String,
    /** Pełna nazwa typu z Librusa, np. „Nieobecność uspr.”. */
    val typeName: String,
    /** 1 albo 2. */
    val semester: Int,
)

/** Liczniki wpisów jednego rodzaju i wynikająca z nich frekwencja. */
data class AttendanceCounts(
    val present: Int = 0,
    val late: Int = 0,
    val absent: Int = 0,
    val excused: Int = 0,
    val released: Int = 0,
) {
    val total: Int get() = present + late + absent + excused + released
    val absences: Int get() = absent + excused

    /**
     * Frekwencja w procentach jak w Librusie: obniżają ją tylko nieobecności
     * (usprawiedliwione i nie); spóźnienie i zwolnienie to obecność. Null, gdy brak wpisów.
     */
    val percent: Double? get() = if (total == 0) null else (total - absences) * 100.0 / total

    fun of(kind: AttendanceKind): Int = when (kind) {
        AttendanceKind.PRESENT -> present
        AttendanceKind.LATE -> late
        AttendanceKind.ABSENT -> absent
        AttendanceKind.EXCUSED -> excused
        AttendanceKind.RELEASED -> released
    }

    operator fun plus(kind: AttendanceKind) = when (kind) {
        AttendanceKind.PRESENT -> copy(present = present + 1)
        AttendanceKind.LATE -> copy(late = late + 1)
        AttendanceKind.ABSENT -> copy(absent = absent + 1)
        AttendanceKind.EXCUSED -> copy(excused = excused + 1)
        AttendanceKind.RELEASED -> copy(released = released + 1)
    }
}

data class SubjectAttendance(
    val subject: String,
    val counts: AttendanceCounts,
    /** Nieobecności, spóźnienia i zwolnienia z tego przedmiotu, od najnowszych. */
    val notable: List<AttendanceEntry>,
)

/** Wpisy z jednego dnia, które warto pokazać (nieobecności, spóźnienia, zwolnienia). */
data class AttendanceDay(val date: LocalDate, val entries: List<AttendanceEntry>)

data class AttendanceSummary(
    val total: AttendanceCounts,
    /** Przedmioty od najniższej frekwencji. */
    val subjects: List<SubjectAttendance>,
    /** Dni z nieobecnościami, spóźnieniami albo zwolnieniami, od najnowszych. */
    val days: List<AttendanceDay>,
)

/** Okres, z którego liczymy frekwencję. */
enum class AttendancePeriod { SEMESTER_1, SEMESTER_2, YEAR }

object AttendanceStats {

    /** Minimalna wymagana frekwencja (75%) - poniżej uczeń może nie zostać sklasyfikowany z przedmiotu. */
    const val CLASSIFICATION_THRESHOLD = 75.0

    fun summarize(entries: List<AttendanceEntry>, period: AttendancePeriod): AttendanceSummary {
        val selected = when (period) {
            AttendancePeriod.SEMESTER_1 -> entries.filter { it.semester == 1 }
            AttendancePeriod.SEMESTER_2 -> entries.filter { it.semester == 2 }
            AttendancePeriod.YEAR -> entries
        }
        val newestFirst = compareByDescending<AttendanceEntry> { it.date }.thenBy { it.lessonNo }

        val subjects = selected.groupBy { it.subject }.map { (subject, list) ->
            SubjectAttendance(
                subject = subject,
                counts = list.fold(AttendanceCounts()) { acc, e -> acc + e.kind },
                notable = list.filter(::isNotable).sortedWith(newestFirst),
            )
        }.sortedWith(
            compareBy<SubjectAttendance> { it.counts.percent ?: 100.0 }
                .thenByDescending { it.counts.absences }
                .thenBy { it.subject.lowercase() },
        )

        val days = selected.filter(::isNotable)
            .groupBy { it.date }
            .map { (date, list) -> AttendanceDay(date, list.sortedBy { it.lessonNo }) }
            .sortedByDescending { it.date }

        return AttendanceSummary(
            total = selected.fold(AttendanceCounts()) { acc, e -> acc + e.kind },
            subjects = subjects,
            days = days,
        )
    }

    /**
     * Zapas nieobecności do progu 75%, liczony z lekcji, które już się odbyły. Liczba dodatnia: tyle
     * kolejnych lekcji można opuścić. Zero: następna nieobecność zejdzie poniżej progu. Ujemna:
     * na tylu kolejnych lekcjach trzeba być, żeby wrócić do progu.
     */
    fun allowance(counts: AttendanceCounts): Int {
        val threshold = CLASSIFICATION_THRESHOLD.toInt()
        val margin = (counts.total - counts.absences) * 100 - threshold * counts.total
        if (margin >= 0) return margin / threshold
        val perLesson = 100 - threshold
        return -((-margin + perLesson - 1) / perLesson)
    }

    /**
     * Nowe nieobecności i spóźnienia względem poprzedniego pobrania, także wtedy, gdy nauczyciel
     * zmienił wpis „obecny”. Usprawiedliwienie znanej nieobecności nie jest nowym wpisem.
     */
    fun added(previous: List<AttendanceEntry>, current: List<AttendanceEntry>): List<AttendanceEntry> {
        val known = previous.associate { it.id to it.kind }
        return current
            .filter { it.kind == AttendanceKind.ABSENT || it.kind == AttendanceKind.LATE }
            .filter { entry -> known[entry.id].let { it == null || it == AttendanceKind.PRESENT } }
            .sortedWith(compareByDescending<AttendanceEntry> { it.date }.thenBy { it.lessonNo })
    }

    /** Domyślny okres: bieżący semestr (drugi, gdy są już z niego wpisy). */
    fun defaultPeriod(entries: List<AttendanceEntry>): AttendancePeriod =
        if (entries.any { it.semester == 2 }) AttendancePeriod.SEMESTER_2 else AttendancePeriod.SEMESTER_1

    private fun isNotable(entry: AttendanceEntry) = entry.kind != AttendanceKind.PRESENT
}
