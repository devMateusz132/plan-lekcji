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

    /**
     * Logowanie e-mailem konta Librus albo loginem Synergii (np. 1234567u) — rozpoznajemy po „@”.
     * Rzuca [LibrusException], gdy logowanie się nie uda.
     */
    suspend fun login(identifier: String, password: String): LoginResult {
        val id = identifier.trim()
        if ('@' !in id) return loginSynergia(id, password)

        val tokens = client.login(id, password)
        val accounts = client.accounts(tokens.accessToken)
        return when (accounts.size) {
            0 -> throw LibrusException(LibrusErrorKind.NO_STUDENT_ACCOUNTS)
            1 -> finishLogin(tokens, accounts.single())
            else -> LoginResult.ChooseAccount(tokens, accounts)
        }
    }

    private suspend fun loginSynergia(login: String, password: String): LoginResult.Done {
        // Sesja Synergii to ciasteczka (zaszyfrowane w SessionStore jak tokeny), nie token API.
        val cookies = client.loginSynergia(login, password)
        val name = runCatching { client.me(ApiAuth.SynergiaCookies(cookies)) }.getOrNull()
        start(
            LibrusSession(
                accessToken = cookies,
                refreshToken = "",
                expiresAtMillis = System.currentTimeMillis() + SYNERGIA_REFRESH_EVERY_MILLIS,
                accountLogin = login,
                studentName = name,
                mode = LoginMode.SYNERGIA,
            ),
        )
        return LoginResult.Done
    }

    suspend fun finishLogin(tokens: PortalTokens, account: SynergiaAccount): LoginResult.Done {
        start(LibrusSession(tokens.accessToken, tokens.refreshToken, tokens.expiresAtMillis, account.login, account.studentName, LoginMode.PORTAL))
        return LoginResult.Done
    }

    private suspend fun start(session: LibrusSession) {
        sessions.save(session)
        status.clear()
        schedule.clearAll()
        sync()
        SyncScheduler.schedulePeriodic(context)
    }

    suspend fun logout() {
        SyncScheduler.cancel(context)
        sessions.clear()
        status.clear()
        schedule.clearAll() // bez logowania aplikacja nie pokazuje żadnego planu
        WidgetRefresher.refresh(context)
    }

    /**
     * Pobiera bieżący i następny tydzień. Zwraca null przy sukcesie albo rodzaj błędu
     * (zapisany też w [SyncStatusStore]). Przy błędzie zostaje ostatnio pobrany plan.
     */
    suspend fun sync(): LibrusErrorKind? = mutex.withLock {
        val session = sessions.session.value ?: return null
        status.started()
        try {
            val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val (lessons, name) = when (session.mode) {
                // E-mail: token portalu → świeży token konta ucznia → plan.
                LoginMode.PORTAL -> {
                    val account = withToken { client.freshAccount(it, session.accountLogin) }
                    val apiToken = account.accessToken
                        ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "fresh account without token")
                    val auth = ApiAuth.Bearer(apiToken)
                    download(auth, monday) to (account.studentName ?: nameIfMissing(auth))
                }
                // Login Synergii: ciasteczka sesji → plan z gateway API Synergii.
                LoginMode.SYNERGIA -> withToken { cookies ->
                    val auth = ApiAuth.SynergiaCookies(cookies)
                    download(auth, monday) to nameIfMissing(auth)
                }
            }

            val previous = schedule.getLessons(monday, monday.plusDays(13))
            schedule.replaceLessons(monday, monday.plusDays(13), lessons)
            if (settings.settings.value.changes) {
                Notifications.showChanges(context, ScheduleDiff.compute(previous, lessons, LocalDateTime.now()))
            }

            sessions.session.value?.let { current ->
                if (current.studentName == null && name != null) sessions.save(current.copy(studentName = name))
            }
            status.succeeded(System.currentTimeMillis())
            WidgetRefresher.refresh(context)
            null
        } catch (e: LibrusException) {
            // Sesja odrzucona nawet po odświeżeniu — trzeba zalogować się ponownie (ekran logowania).
            if (e.kind == LibrusErrorKind.SESSION_EXPIRED && sessions.session.value != null) {
                SyncScheduler.cancel(context)
                sessions.clear()
            }
            status.failed(e.kind)
            e.kind
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            status.failed(LibrusErrorKind.UNEXPECTED)
            LibrusErrorKind.UNEXPECTED
        }
    }

    private suspend fun download(auth: ApiAuth, monday: LocalDate) =
        client.dictionaries(auth).let { dictionaries ->
            client.timetable(auth, monday, dictionaries) + client.timetable(auth, monday.plusWeeks(1), dictionaries)
        }

    private suspend fun nameIfMissing(auth: ApiAuth): String? =
        if (sessions.session.value?.studentName != null) null else runCatching { client.me(auth) }.getOrNull()

    /**
     * Wywołuje [block] z ważnym tokenem sesji (portalu albo Synergii): odświeża go, gdy wygasł,
     * i ponawia raz, gdy serwer go odrzuci. Gdy nie da się odświeżyć — sesja jest kasowana
     * i aplikacja wraca do ekranu logowania.
     */
    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        var session = sessions.session.value ?: throw LibrusException(LibrusErrorKind.SESSION_EXPIRED)
        var refreshed = false
        if (System.currentTimeMillis() > session.expiresAtMillis - 60_000) {
            session = refreshSession(session)
            refreshed = true
        }
        return try {
            block(session.accessToken)
        } catch (e: LibrusException) {
            if (e.kind != LibrusErrorKind.SESSION_EXPIRED || refreshed) throw e
            block(refreshSession(session).accessToken)
        }
    }

    private suspend fun refreshSession(session: LibrusSession): LibrusSession {
        val updated = try {
            when (session.mode) {
                LoginMode.PORTAL -> client.refresh(session.refreshToken).let { tokens ->
                    session.copy(
                        accessToken = tokens.accessToken,
                        refreshToken = tokens.refreshToken,
                        expiresAtMillis = tokens.expiresAtMillis,
                    )
                }
                LoginMode.SYNERGIA -> session.copy(
                    accessToken = client.refreshSynergia(session.accessToken),
                    expiresAtMillis = System.currentTimeMillis() + SYNERGIA_REFRESH_EVERY_MILLIS,
                )
            }
        } catch (e: LibrusException) {
            if (e.kind == LibrusErrorKind.SESSION_EXPIRED) {
                SyncScheduler.cancel(context)
                sessions.clear()
            }
            throw e
        }
        sessions.save(updated)
        return updated
    }

    private companion object {
        /** Sesję Synergii odświeżamy (jak strona) przed synchronizacją, jeśli minęło tyle czasu. */
        const val SYNERGIA_REFRESH_EVERY_MILLIS = 20 * 60 * 1000L
    }
}
