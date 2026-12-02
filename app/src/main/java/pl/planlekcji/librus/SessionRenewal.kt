package pl.planlekcji.librus

/**
 * Wywołuje [block] z ważną sesją. Gdy sesja wygasła (z góry albo serwer ją odrzucił),
 * próbuje po kolei sposobów odnowienia z [renewals] — najpierw zwykłego odświeżenia,
 * potem ponownego zalogowania zapamiętanymi danymi — i powtarza [block].
 *
 * Tylko [LibrusErrorKind.SESSION_EXPIRED] przechodzi do następnego sposobu; inne błędy
 * (brak sieci, złe hasło) od razu wychodzą na zewnątrz. Gdy sposoby się skończą —
 * SESSION_EXPIRED, czyli trzeba zalogować się ręcznie.
 */
internal suspend fun <S, T> withRenewal(
    initial: S,
    isExpired: (S) -> Boolean,
    renewals: List<suspend (S) -> S>,
    block: suspend (S) -> T,
): T {
    val remaining = ArrayDeque(renewals)

    suspend fun renew(session: S): S {
        while (true) {
            val next = remaining.removeFirstOrNull()
                ?: throw LibrusException(LibrusErrorKind.SESSION_EXPIRED, "no more ways to renew")
            try {
                return next(session)
            } catch (e: LibrusException) {
                if (e.kind != LibrusErrorKind.SESSION_EXPIRED) throw e
            }
        }
    }

    var session = if (isExpired(initial)) renew(initial) else initial
    while (true) {
        try {
            return block(session)
        } catch (e: LibrusException) {
            if (e.kind != LibrusErrorKind.SESSION_EXPIRED || remaining.isEmpty()) throw e
            session = renew(session)
        }
    }
}
