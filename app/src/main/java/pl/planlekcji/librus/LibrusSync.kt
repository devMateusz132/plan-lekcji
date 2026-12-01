package pl.planlekcji.librus

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.planlekcji.data.ScheduleRepository
import pl.planlekcji.domain.ScheduleDiff
import pl.planlekcji.notify.Notifications
import pl.planlekcji.notify.SettingsStore
import pl.planlekcji.sync.SyncScheduler
import pl.planlekcji.widget.WidgetRefresher
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/** Logowanie, wylogowanie i synchronizacja planu z Librusa do lokalnej bazy. */
class LibrusSync(
    private val context: Context,
    private val client: LibrusClient,
    private val sessions: SessionStore,
    private val status: SyncStatusStore,
    private val schedule: ScheduleRepository,
    private val settings: SettingsStore,
) {
    private val mutex = Mutex()

    sealed interface LoginResult {
        data object Done : LoginResult

        /** Do konta Librus podpiętych jest kilka kont uczniów — trzeba wybrać jedno. */
        data class ChooseAccount(val tokens: PortalTokens, val accounts: List<SynergiaAccount>) : LoginResult
    }

    /** Rzuca [LibrusException], gdy logowanie się nie uda. */
    suspend fun login(email: String, password: String): LoginResult {
        val tokens = client.login(email.trim(), password)
        val accounts = client.accounts(tokens.accessToken)
        return when (accounts.size) {
            0 -> throw LibrusException(LibrusErrorKind.NO_STUDENT_ACCOUNTS)
            1 -> finishLogin(tokens, accounts.single())
            else -> LoginResult.ChooseAccount(tokens, accounts)
        }
    }

    suspend fun finishLogin(tokens: PortalTokens, account: SynergiaAccount): LoginResult.Done {
        sessions.save(
            LibrusSession(
                portalAccessToken = tokens.accessToken,
                portalRefreshToken = tokens.refreshToken,
                portalExpiresAtMillis = tokens.expiresAtMillis,
                accountLogin = account.login,
                studentName = account.studentName,
            ),
        )
        status.clear()
        schedule.clearAll() // usuwa przykładowy plan
        sync()
        SyncScheduler.schedulePeriodic(context)
        return LoginResult.Done
    }

    suspend fun logout() {
        SyncScheduler.cancel(context)
        sessions.clear()
        status.clear()
        schedule.clearAll()
        schedule.ensureSampleData(LocalDate.now())
        WidgetRefresher.refresh(context)
    }

    /**
     * Pobiera bieżący i następny tydzień. Zwraca null przy sukcesie albo rodzaj błędu
     * (zapisany też w [SyncStatusStore]). Przy błędzie zostaje ostatnio pobrany plan.
     */
    suspend fun sync(): LibrusErrorKind? = mutex.withLock {
        if (sessions.session.value == null) return null
        status.started()
        try {
            val account = withPortalToken { token ->
                client.freshAccount(token, sessions.session.value!!.accountLogin)
            }
            val apiToken = account.accessToken
                ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "fresh account without token")

            val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val dictionaries = client.dictionaries(apiToken)
            val lessons = client.timetable(apiToken, monday, dictionaries) +
                client.timetable(apiToken, monday.plusWeeks(1), dictionaries)
            val previous = schedule.getLessons(monday, monday.plusDays(13))
            schedule.replaceLessons(monday, monday.plusDays(13), lessons)

            if (settings.settings.value.changes) {
                Notifications.showChanges(context, ScheduleDiff.compute(previous, lessons, LocalDateTime.now()))
            }

            val current = sessions.session.value
            if (current != null && current.studentName == null) {
                val name = account.studentName ?: runCatching { client.me(apiToken) }.getOrNull()
                if (name != null) sessions.save(current.copy(studentName = name))
            }
            status.succeeded(System.currentTimeMillis())
            WidgetRefresher.refresh(context)
            null
        } catch (e: LibrusException) {
            status.failed(e.kind)
            e.kind
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            status.failed(LibrusErrorKind.UNEXPECTED)
            LibrusErrorKind.UNEXPECTED
        }
    }

    /**
     * Wywołuje [block] z ważnym tokenem konta Librus: odświeża go, gdy wygasł, i ponawia raz,
     * gdy portal odrzuci token. Gdy nie da się odświeżyć — sesja jest kasowana (trzeba się zalogować).
     */
    private suspend fun <T> withPortalToken(block: suspend (String) -> T): T {
        var session = sessions.session.value ?: throw LibrusException(LibrusErrorKind.SESSION_EXPIRED)
        var refreshed = false
        if (System.currentTimeMillis() > session.portalExpiresAtMillis - 60_000) {
            session = refreshSession(session)
            refreshed = true
        }
        return try {
            block(session.portalAccessToken)
        } catch (e: LibrusException) {
            if (e.kind != LibrusErrorKind.SESSION_EXPIRED || refreshed) throw e
            block(refreshSession(session).portalAccessToken)
        }
    }

    private suspend fun refreshSession(session: LibrusSession): LibrusSession {
        val tokens = try {
            client.refresh(session.portalRefreshToken)
        } catch (e: LibrusException) {
            if (e.kind == LibrusErrorKind.SESSION_EXPIRED) {
                SyncScheduler.cancel(context)
                sessions.clear()
            }
            throw e
        }
        val updated = session.copy(
            portalAccessToken = tokens.accessToken,
            portalRefreshToken = tokens.refreshToken,
            portalExpiresAtMillis = tokens.expiresAtMillis,
        )
        sessions.save(updated)
        return updated
    }
}
