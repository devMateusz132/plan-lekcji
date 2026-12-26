package pl.planlekcji.librus

import android.content.Context
import android.util.Log
import pl.planlekcji.BuildConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.planlekcji.data.AttendanceRepository
import pl.planlekcji.data.EventRepository
import pl.planlekcji.data.GradeRepository
import pl.planlekcji.data.LuckyNumberStore
import pl.planlekcji.data.RoomPresetDownloader
import pl.planlekcji.data.RoomPresetStore
import pl.planlekcji.data.ScheduleRepository
import pl.planlekcji.domain.AttendanceEntry
import pl.planlekcji.domain.GradeStats
import pl.planlekcji.domain.Lesson
import pl.planlekcji.domain.LuckyNumber
import pl.planlekcji.domain.ScheduleDiff
import pl.planlekcji.domain.AttendanceStats
import pl.planlekcji.domain.SchoolEvents
import pl.planlekcji.domain.SyncPolicy
import pl.planlekcji.notify.Notifications
import pl.planlekcji.notify.SettingsStore
import pl.planlekcji.sync.QuickSyncAlarm
import pl.planlekcji.sync.SyncScheduler
import pl.planlekcji.widget.WidgetRefresher
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/** Logowanie, wylogowanie i synchronizacja planu i frekwencji z Librusa do lokalnej bazy. */
class LibrusSync(
    private val context: Context,
    private val client: LibrusClient,
    private val sessions: SessionStore,
    private val status: SyncStatusStore,
    private val schedule: ScheduleRepository,
    private val settings: SettingsStore,
    private val credentials: CredentialStore,
    private val attendance: AttendanceRepository,
    private val presets: RoomPresetStore,
    private val presetDownloader: RoomPresetDownloader,
    private val luckyNumbers: LuckyNumberStore,
    private val grades: GradeRepository,
    private val events: EventRepository,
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
    suspend fun login(identifier: String, password: String, remember: Boolean): LoginResult {
        val id = identifier.trim()
        if ('@' !in id) return loginSynergia(id, password, remember)

        val tokens = client.login(id, password)
        // Dane zapisujemy od razu po potwierdzeniu przez Librusa — przed pierwszą synchronizacją.
        rememberLogin(id, password, remember)
        val accounts = client.accounts(tokens.accessToken)
        return when (accounts.size) {
            0 -> throw LibrusException(LibrusErrorKind.NO_STUDENT_ACCOUNTS)
            1 -> finishLogin(tokens, accounts.single())
            else -> LoginResult.ChooseAccount(tokens, accounts)
        }
    }

    private suspend fun loginSynergia(login: String, password: String, remember: Boolean): LoginResult.Done {
        // Sesja Synergii to ciasteczka (zaszyfrowane w SessionStore jak tokeny), nie token API.
        val cookies = client.loginSynergia(login, password)
        rememberLogin(login, password, remember)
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
        attendance.clear()
        presets.clear()
        luckyNumbers.clear()
        grades.clear()
        events.clear()
        cachedDictionaries = null
        sync(forceAttendance = true, forceExtras = true)
        SyncScheduler.schedulePeriodic(context)
    }

    /**
     * „Zapamiętaj logowanie”: po udanym logowaniu zapisuje (zaszyfrowane) dane logowania
     * albo usuwa wcześniej zapisane, gdy pole nie było zaznaczone.
     */
    private fun rememberLogin(identifier: String, password: String, remember: Boolean) {
        if (remember) credentials.save(SavedCredentials(identifier.trim(), password)) else credentials.clear()
    }

    fun forgetLogin() = credentials.clear()

    suspend fun logout() {
        SyncScheduler.cancel(context)
        QuickSyncAlarm.cancel(context)
        credentials.clear()
        sessions.clear()
        status.clear()
        schedule.clearAll() // bez logowania aplikacja nie pokazuje żadnego planu
        attendance.clear()
        presets.clear()
        luckyNumbers.clear()
        grades.clear()
        events.clear()
        cachedDictionaries = null
        WidgetRefresher.refresh(context)
    }

    /**
     * Synchronizacja w tle: łączy się z Librusem tylko wtedy, gdy według [SyncPolicy]
     * plan albo frekwencja są już nieświeże (w nocy wcale). Zwraca null, gdy nic nie robiła.
     */
    suspend fun syncIfDue(): LibrusErrorKind? {
        if (sessions.session.value == null) return null
        val now = LocalDateTime.now()
        val current = status.status.value
        val timetableDue = SyncPolicy.timetableDue(now, since(current.lastSuccessAtMillis))
        val attendanceDue = SyncPolicy.attendanceDue(now, since(current.attendanceAtMillis))
        if (!timetableDue && !attendanceDue) return null
        return sync()
    }

    /**
     * Pobiera bieżący i następny tydzień planu, a frekwencję — gdy [forceAttendance] albo gdy
     * według [SyncPolicy] jest nieświeża. Zwraca null przy sukcesie albo rodzaj błędu planu
     * (zapisany też w [SyncStatusStore]). Przy błędzie zostaje ostatnio pobrany plan.
     */
    suspend fun sync(
        forceAttendance: Boolean = false,
        forcePreset: Boolean = false,
        forceExtras: Boolean = false,
    ): LibrusErrorKind? = mutex.withLock {
        sessions.session.value ?: return null
        status.started()
        val withAttendance = forceAttendance ||
            SyncPolicy.attendanceDue(LocalDateTime.now(), since(status.status.value.attendanceAtMillis)) ||
            status.status.value.attendanceAtMillis == null
        try {
            val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val fetched = withApi { auth, knownName ->
                fetch(auth, monday, withAttendance, knownName, forcePreset).also {
                    syncExtras(auth, it.dictionaries, if (forceExtras) 0L else FULL_EXTRAS_EVERY_MILLIS)
                }
            }

            fetched.className?.let { presets.classChecked(it, System.currentTimeMillis()) }
            fetched.luckyNumber?.let(luckyNumbers::save)
            refreshPresetIfDue(forcePreset)

            applyTimetable(monday, monday.plusDays(13), fetched.lessons)

            when (val result = fetched.attendance) {
                null -> Unit
                is AttendanceResult.Loaded -> {
                    // Pierwsze pobranie po zalogowaniu niczego nie ogłasza, bo wszystko byłoby „nowe”.
                    val announce = status.status.value.attendanceAtMillis != null && settings.settings.value.attendance
                    val previous = attendance.all()
                    attendance.replace(result.entries)
                    status.attendanceSucceeded(System.currentTimeMillis())
                    if (announce) Notifications.showNewAttendance(context, AttendanceStats.added(previous, result.entries))
                }
                is AttendanceResult.Failed -> status.attendanceFailed(result.kind)
            }

            sessions.session.value?.let { current ->
                if (current.studentName == null && fetched.name != null) sessions.save(current.copy(studentName = fetched.name))
            }
            status.succeeded(System.currentTimeMillis())
            WidgetRefresher.refresh(context)
            null
        } catch (e: LibrusException) {
            failure(e.kind)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                status.stopped()
                throw e
            }
            failure(LibrusErrorKind.UNEXPECTED)
        }
    }

    /**
     * Szybkie sprawdzenie zmian (alarm z [pl.planlekcji.domain.QuickSyncPlanner]): tylko plan bieżącego
     * tygodnia (w piątek i w weekend także następnego), a oceny i terminarz najwyżej co pół godziny.
     * Gdy akurat trwa pełna synchronizacja albo była przed chwilą, nic nie robi. Brak sieci
     * nie zmienia stanu w aplikacji, bo kolejne sprawdzenie i tak przyjdzie za kilka minut.
     */
    suspend fun quickSync(): LibrusErrorKind? {
        if (sessions.session.value == null) return null
        val last = status.status.value.lastSuccessAtMillis
        if (last != null && System.currentTimeMillis() - last < QUICK_MIN_GAP_MILLIS) return null
        if (!mutex.tryLock()) return null
        try {
            status.started()
            val today = LocalDate.now()
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weeks = if (today.dayOfWeek >= DayOfWeek.FRIDAY) 2L else 1L
            withApi { auth, _ ->
                val dictionaries = cachedDictionaries ?: client.dictionaries(auth).also { cachedDictionaries = it }
                val lessons = (0L until weeks).flatMap { client.timetable(auth, monday.plusWeeks(it), dictionaries) }
                applyTimetable(monday, monday.plusDays(weeks * 7 - 1), lessons)
                syncExtras(auth, dictionaries, QUICK_EXTRAS_EVERY_MILLIS)
            }
            status.succeeded(System.currentTimeMillis())
            WidgetRefresher.refresh(context)
            return null
        } catch (e: LibrusException) {
            if (e.kind == LibrusErrorKind.NETWORK || e.kind == LibrusErrorKind.MAINTENANCE) {
                status.stopped()
                return e.kind
            }
            return failure(e.kind)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                status.stopped()
                throw e
            }
            return failure(LibrusErrorKind.UNEXPECTED)
        } finally {
            mutex.unlock()
        }
    }

    /** Zapisuje plan z zakresu dat i powiadamia o zmianach względem poprzedniego. */
    private suspend fun applyTimetable(from: LocalDate, to: LocalDate, lessons: List<Lesson>) {
        val previous = schedule.getLibrusLessons(from, to)
        schedule.replaceLessons(from, to, lessons)
        if (settings.settings.value.changes) {
            // Porównujemy plan tak, jak go widać w aplikacji (z salami z rozpiski).
            val changes = ScheduleDiff.compute(schedule.withRooms(previous), schedule.withRooms(lessons), LocalDateTime.now())
            Notifications.showChanges(context, changes)
        }
    }

    /**
     * Oceny i terminarz, gdy ostatnio pobrane dawniej niż [minGapMillis] temu. Ich błąd nie psuje planu
     * (zapisujemy go osobno), tylko wygasła sesja wychodzi wyżej. Pierwsze pobranie po zalogowaniu
     * niczego nie ogłasza, bo wszystko byłoby „nowe”.
     */
    private suspend fun syncExtras(auth: ApiAuth, dictionaries: Dictionaries, minGapMillis: Long) {
        val now = System.currentTimeMillis()
        val current = status.status.value
        val notify = settings.settings.value

        if (current.gradesAtMillis == null || now - current.gradesAtMillis >= minGapMillis) {
            try {
                // Zapisane oceny mają kategorie, więc ich brak to chwilowy błąd Librusa, a nie ustawienie szkoły.
                val loaded = client.grades(auth, dictionaries, requireCategories = grades.hasCategories())
                val previous = grades.ids()
                grades.replace(loaded)
                status.gradesSucceeded(now)
                if (current.gradesAtMillis != null && notify.grades) {
                    Notifications.showNewGrades(context, GradeStats.added(previous, loaded), loaded)
                }
            } catch (e: LibrusException) {
                if (e.kind == LibrusErrorKind.SESSION_EXPIRED) throw e
                Log.i("Librus", "grades failed: ${e.kind}")
                status.gradesFailed(e.kind)
            }
        }

        if (current.eventsAtMillis == null || now - current.eventsAtMillis >= minGapMillis) {
            try {
                val loaded = client.events(auth, dictionaries)
                val previous = events.ids()
                events.replace(loaded)
                status.eventsSucceeded(now)
                if (current.eventsAtMillis != null && notify.events) {
                    Notifications.showNewEvents(context, SchoolEvents.added(previous, loaded, LocalDate.now()))
                }
            } catch (e: LibrusException) {
                if (e.kind == LibrusErrorKind.SESSION_EXPIRED) throw e
                Log.i("Librus", "events failed: ${e.kind}")
            }
        }
    }

    /** Sesja odrzucona nawet po odświeżeniu: trzeba zalogować się ponownie (ekran logowania). */
    private fun failure(kind: LibrusErrorKind): LibrusErrorKind {
        if (kind == LibrusErrorKind.SESSION_EXPIRED && sessions.session.value != null) {
            SyncScheduler.cancel(context)
            QuickSyncAlarm.cancel(context)
            sessions.clear()
        }
        status.failed(kind)
        return kind
    }

    /**
     * Wywołuje [block] z dostępem do API ucznia. E-mail: token portalu, potem świeży token konta ucznia.
     * Login Synergii: ciasteczka sesji i gateway API Synergii.
     */
    private suspend fun <T> withApi(block: suspend (auth: ApiAuth, knownName: String?) -> T): T {
        val session = sessions.session.value ?: throw LibrusException(LibrusErrorKind.SESSION_EXPIRED)
        return when (session.mode) {
            LoginMode.PORTAL -> {
                val account = withToken { client.freshAccount(it, session.accountLogin) }
                val apiToken = account.accessToken
                    ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "fresh account without token")
                block(ApiAuth.Bearer(apiToken), account.studentName)
            }
            LoginMode.SYNERGIA -> withToken { cookies -> block(ApiAuth.SynergiaCookies(cookies), null) }
        }
    }

    /** Słowniki z ostatniej pełnej synchronizacji, żeby szybkie sprawdzenie nie pobierało ich za każdym razem. */
    @Volatile
    private var cachedDictionaries: Dictionaries? = null

    private sealed interface AttendanceResult {
        data class Loaded(val entries: List<AttendanceEntry>) : AttendanceResult
        data class Failed(val kind: LibrusErrorKind) : AttendanceResult
    }

    private class Fetched(
        val lessons: List<Lesson>,
        val name: String?,
        val attendance: AttendanceResult?,
        val className: String?,
        val luckyNumber: LuckyNumber?,
        val dictionaries: Dictionaries,
    )

    private suspend fun fetch(
        auth: ApiAuth,
        monday: LocalDate,
        withAttendance: Boolean,
        knownName: String?,
        forceClass: Boolean,
    ): Fetched {
        val dictionaries = client.dictionaries(auth).also { cachedDictionaries = it }
        val lessons = client.timetable(auth, monday, dictionaries) +
            client.timetable(auth, monday.plusWeeks(1), dictionaries)
        // Frekwencja nie może zepsuć planu: jej błąd (np. szkoła ją ukrywa) zapisujemy osobno.
        // Tylko wygasła sesja wychodzi wyżej, żeby odnowić ją i spróbować jeszcze raz.
        val attendanceResult = if (!withAttendance) null else try {
            AttendanceResult.Loaded(client.attendance(auth, dictionaries.subjects))
        } catch (e: LibrusException) {
            if (e.kind == LibrusErrorKind.SESSION_EXPIRED) throw e
            Log.i("Librus", "attendance failed: ${e.kind}")
            AttendanceResult.Failed(e.kind)
        }
        return Fetched(
            lessons, knownName ?: nameIfMissing(auth), attendanceResult, classIfDue(auth, forceClass), luckyNumber(auth), dictionaries,
        )
    }

    /** Szczęśliwy numerek przy każdej synchronizacji (jedno małe zapytanie); jego błąd nie psuje planu. */
    private suspend fun luckyNumber(auth: ApiAuth): LuckyNumber? =
        try {
            client.luckyNumber(auth)
        } catch (e: LibrusException) {
            if (e.kind == LibrusErrorKind.SESSION_EXPIRED) throw e
            Log.i("Librus", "lucky number failed: ${e.kind}")
            null
        }

    /** Klasę sprawdzamy raz na dobę (i przy „Odśwież rozpiskę”); jej błąd nie psuje synchronizacji planu. */
    private suspend fun classIfDue(auth: ApiAuth, force: Boolean): String? {
        val checkedAt = presets.state.value.classCheckedAtMillis
        if (!force && checkedAt != null && System.currentTimeMillis() - checkedAt < CLASS_CHECK_MILLIS) return null
        return try {
            client.studentClass(auth)
        } catch (e: LibrusException) {
            if (e.kind == LibrusErrorKind.SESSION_EXPIRED) throw e
            Log.i("Librus", "class failed: ${e.kind}")
            null
        }
    }

    /**
     * Przy otwarciu aplikacji: sprawdza na GitHubie, czy rozpiska sal się zmieniła (bez łączenia z Librusem).
     * Po zmianie odświeża widgety, przypomnienia i lekcję na żywo.
     */
    private var luckyCheckedAtMillis = 0L

    /**
     * Przy otwarciu aplikacji: sam szczęśliwy numerek (jedno małe zapytanie, bez całego planu).
     * Gdy akurat trwa synchronizacja, nic nie robi, bo ona i tak pobierze numerek. Błędy pomija po cichu.
     */
    suspend fun refreshLuckyNumberOnOpen() {
        val session = sessions.session.value ?: return
        if (System.currentTimeMillis() - luckyCheckedAtMillis < LUCKY_ON_OPEN_MILLIS) return
        if (!mutex.tryLock()) return
        try {
            luckyCheckedAtMillis = System.currentTimeMillis()
            val lucky = when (session.mode) {
                LoginMode.PORTAL -> withToken { portalToken ->
                    client.freshAccount(portalToken, session.accountLogin).accessToken?.let { luckyNumber(ApiAuth.Bearer(it)) }
                }
                LoginMode.SYNERGIA -> withToken { cookies -> luckyNumber(ApiAuth.SynergiaCookies(cookies)) }
            }
            lucky?.let(luckyNumbers::save)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.i("Librus", "lucky number on open failed: ${e.javaClass.simpleName}")
        } finally {
            mutex.unlock()
        }
    }

    suspend fun refreshPresetOnOpen() {
        val state = presets.state.value
        if (sessions.session.value == null || state.className == null) return
        val checkedAt = state.presetCheckedAtMillis
        if (checkedAt != null && System.currentTimeMillis() - checkedAt < PRESET_ON_OPEN_MILLIS) return
        val before = state.preset
        refreshPresetIfDue(force = true)
        if (presets.state.value.preset != before) WidgetRefresher.refresh(context)
    }

    /** Rozpiskę sal z GitHuba pobieramy co kilka godzin (i od razu po zmianie klasy, przy otwarciu aplikacji albo na prośbę). */
    private suspend fun refreshPresetIfDue(force: Boolean) {
        val state = presets.state.value
        val className = state.className ?: return
        val checkedAt = state.presetCheckedAtMillis
        if (!force && checkedAt != null && System.currentTimeMillis() - checkedAt < PRESET_CHECK_MILLIS) return
        val now = System.currentTimeMillis()
        when (val result = presetDownloader.download(className)) {
            is RoomPresetDownloader.Result.Loaded -> presets.presetDownloaded(result.text, result.preset, now)
            RoomPresetDownloader.Result.Missing -> presets.presetMissing(now)
            is RoomPresetDownloader.Result.Failed -> presets.presetFailed(result.reason, now)
        }
    }

    private fun since(millis: Long?): Duration? =
        millis?.let { Duration.ofMillis((System.currentTimeMillis() - it).coerceAtLeast(0)) }

    private suspend fun nameIfMissing(auth: ApiAuth): String? =
        if (sessions.session.value?.studentName != null) null else runCatching { client.me(auth) }.getOrNull()

    /**
     * Wywołuje [block] z ważną sesją (token portalu albo ciasteczka Synergii). Gdy sesja wygasła:
     * najpierw zwykłe odświeżenie, a gdy Librus je odrzuci — ciche ponowne logowanie zapamiętanymi
     * danymi („Zapamiętaj logowanie”). Gdy i to się nie uda, [sync] kasuje sesję i aplikacja
     * wraca do ekranu logowania.
     */
    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        val session = sessions.session.value ?: throw LibrusException(LibrusErrorKind.SESSION_EXPIRED)
        return withRenewal(
            initial = session,
            // FORCE_SESSION_RENEWAL: tylko w buildzie testowym (-PforceSessionRenewal=true) — sprawdza
            // ciche ponowne logowanie bez czekania, aż Librus naprawdę zakończy sesję.
            isExpired = { BuildConfig.FORCE_SESSION_RENEWAL || System.currentTimeMillis() > it.expiresAtMillis - 60_000 },
            renewals = listOf(::refreshSession, ::relogin),
            block = { block(it.accessToken) },
        )
    }

    private suspend fun refreshSession(session: LibrusSession): LibrusSession {
        Log.i("Librus", "session renewal: refresh")
        if (BuildConfig.FORCE_SESSION_RENEWAL) throw LibrusException(LibrusErrorKind.SESSION_EXPIRED, "forced (test build)")
        val updated = when (session.mode) {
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
        sessions.save(updated)
        return updated
    }

    /** Ciche ponowne logowanie zapamiętanymi danymi. Bez nich — sesja wygasła. */
    private suspend fun relogin(session: LibrusSession): LibrusSession {
        val saved = credentials.load()
        Log.i("Librus", "session renewal: relogin (remembered=${saved != null})")
        if (saved == null) throw LibrusException(LibrusErrorKind.SESSION_EXPIRED, "login not remembered")
        val renewed = try {
            if ('@' in saved.identifier) {
                val tokens = client.login(saved.identifier, saved.password)
                session.copy(
                    accessToken = tokens.accessToken,
                    refreshToken = tokens.refreshToken,
                    expiresAtMillis = tokens.expiresAtMillis,
                    mode = LoginMode.PORTAL,
                )
            } else {
                session.copy(
                    accessToken = client.loginSynergia(saved.identifier, saved.password),
                    refreshToken = "",
                    expiresAtMillis = System.currentTimeMillis() + SYNERGIA_REFRESH_EVERY_MILLIS,
                    mode = LoginMode.SYNERGIA,
                )
            }
        } catch (e: LibrusException) {
            // Zapamiętane hasło już nie działa (np. zmienione w Librusie) — zapominamy je
            // i prosimy o zalogowanie się ręcznie.
            if (e.kind == LibrusErrorKind.WRONG_CREDENTIALS) {
                credentials.clear()
                throw LibrusException(LibrusErrorKind.SESSION_EXPIRED, "remembered password rejected")
            }
            throw e
        }
        sessions.save(renewed)
        return renewed
    }

    private companion object {
        /** Sesję Synergii odświeżamy (jak strona) przed synchronizacją, jeśli minęło tyle czasu. */
        const val SYNERGIA_REFRESH_EVERY_MILLIS = 20 * 60 * 1000L
        const val CLASS_CHECK_MILLIS = 24 * 60 * 60 * 1000L
        const val PRESET_CHECK_MILLIS = 3 * 60 * 60 * 1000L
        /** Szybkie wyjście i powrót do aplikacji nie pobiera rozpiski drugi raz. */
        const val PRESET_ON_OPEN_MILLIS = 60 * 1000L
        const val LUCKY_ON_OPEN_MILLIS = 60 * 1000L
        /** Szybkie sprawdzenie nie łączy się, gdy plan pobrano przed chwilą. */
        const val QUICK_MIN_GAP_MILLIS = 4 * 60 * 1000L
        /** Oceny i terminarz: przy pełnej synchronizacji najwyżej co 10 minut, przy szybkim sprawdzeniu co pół godziny. */
        const val FULL_EXTRAS_EVERY_MILLIS = 10 * 60 * 1000L
        const val QUICK_EXTRAS_EVERY_MILLIS = 30 * 60 * 1000L
    }
}
