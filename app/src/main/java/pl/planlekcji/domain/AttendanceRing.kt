package pl.planlekcji.domain

/** Podział kółka frekwencji na kolorowe kawałki. */
object AttendanceRing {
    /** Najpierw wszystko, co liczy się jako obecność, potem nieobecności: granica między nimi to procent frekwencji. */
    private val attended = listOf(AttendanceKind.PRESENT, AttendanceKind.LATE, AttendanceKind.RELEASED)
    private val missed = listOf(AttendanceKind.EXCUSED, AttendanceKind.ABSENT)
    val order: List<AttendanceKind> = attended + missed

    /**
     * Długości kawałków w stopniach (razem 360), w kolejności [order], bez zerowych. Kawałek ma co
     * najmniej [minSweep], żeby było widać nawet jeden wpis; brakujące stopnie oddaje największy
     * kawałek z tej samej połowy, więc granica obecności nie przesuwa się względem progu 75%.
     */
    fun sweeps(counts: AttendanceCounts, minSweep: Float): Map<AttendanceKind, Float> {
        if (counts.total == 0) return emptyMap()
        val missedCount = missed.count { counts.of(it) > 0 }
        val attendedCount = attended.count { counts.of(it) > 0 }
        val missedSweep = (360f * counts.absences / counts.total)
            .coerceAtMost(360f - attendedCount * minSweep)
            .coerceAtLeast(missedCount * minSweep)
        return split(counts, attended, 360f - missedSweep, minSweep) + split(counts, missed, missedSweep, minSweep)
    }

    private fun split(counts: AttendanceCounts, kinds: List<AttendanceKind>, sweep: Float, minSweep: Float): Map<AttendanceKind, Float> {
        val used = kinds.filter { counts.of(it) > 0 }
        val largest = used.maxByOrNull { counts.of(it) } ?: return emptyMap()
        val sum = used.sumOf { counts.of(it) }
        val sizes = used.associateWith { (sweep * counts.of(it) / sum).coerceAtLeast(minSweep) }
        return sizes + (largest to sweep - (sizes - largest).values.sum())
    }
}
