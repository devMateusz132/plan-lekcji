package pl.planlekcji.librus

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Jak autoryzować zapytania o plan: token API (logowanie e-mailem) albo sesja Synergii (login). */
sealed interface ApiAuth {
    data class Bearer(val token: String) : ApiAuth
    data class SynergiaCookies(val cookieHeader: String) : ApiAuth
}

/**
 * Klient Librusa działający tak jak aplikacja mobilna Librusa:
 * logowanie na konto Librus (portal.librus.pl, OAuth) → konta uczniów (Synergia) → API z planem.
 *
 * Librus nie ma publicznego API; adresy i kolejność kroków pochodzą z otwartej aplikacji Szkolny.eu.
 * [log] dostaje tylko adresy (host + ścieżka) i kody odpowiedzi — nigdy e-mail, hasło, tokeny ani treść.
 */
class LibrusClient(private val log: (String) -> Unit = {}) {

    private val userAgent = (System.getProperty("http.agent") ?: "Dalvik/2.1.0 Android") + "LibrusMobileApp"

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    // ---------- logowanie na konto Librus ----------

    suspend fun login(email: String, password: String): PortalTokens = io {
        val client = http.newBuilder().cookieJar(MemoryCookieJar()).build()
        val code = when (val first = walk(client, AUTHORIZE_URL.toHttpUrl(), referer = null)) {
            is Step.Code -> first.code
            is Step.Page -> submitLogin(client, first, email, password)
        }
        requestTokens(
            FormBody.Builder()
                .add("client_id", CLIENT_ID)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URL)
                .build(),
        )
    }

    suspend fun refresh(refreshToken: String): PortalTokens = io {
        requestTokens(
            FormBody.Builder()
                .add("client_id", CLIENT_ID)
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .build(),
        )
    }

    // ---------- logowanie loginem Synergii (np. 1234567u) ----------

    /**
     * Logowanie loginem i hasłem Synergii przez ten sam formularz co strona synergia.librus.pl
     * (OAuth, client 46). Wynik to ciasteczka sesji Synergii (DZIENNIKSID, SDZIENNIKSID…),
     * którymi pobieramy plan z `synergia.librus.pl/gateway/api/2.0` — ten sam JSON co API.
     * Zwraca nagłówek `Cookie` (nazwy=wartości); jego treść nigdy nie trafia do logu.
     */
    suspend fun loginSynergia(login: String, password: String): String = io {
        val jar = MemoryCookieJar()
        val client = http.newBuilder().cookieJar(jar).build()

        // 1–3: strona logowania Synergii przekierowuje do formularza OAuth na api.librus.pl.
        var url = SYNERGIA_LOGIN_URL.toHttpUrl()
        var referer = "https://portal.librus.pl/"
        var form: HttpUrl? = null
        for (hop in 0 until MAX_REDIRECTS) {
            val location = client.newCall(browserRequest(url, referer).build()).execute().use { response ->
                val loc = response.header("Location")
                log("GET ${describe(url)} → ${response.code}${loc?.let { " → ${describeLocation(url, it)}" }.orEmpty()}")
                if (response.code == 503) throw LibrusException(LibrusErrorKind.MAINTENANCE, "synergia 503")
                loc
            }
            if (location == null) {
                form = url
                break
            }
            referer = url.toString()
            url = url.resolve(location) ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "bad redirect")
        }
        val loginForm = form ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "no login form")
        if (loginForm.host != "api.librus.pl") throw LibrusException(LibrusErrorKind.UNEXPECTED, "login form on ${loginForm.host}")

        // 4: wysłanie loginu i hasła — odpowiedź JSON {status, goTo} albo przekierowanie.
        val body = FormBody.Builder().add("action", "login").add("login", login).add("pass", password).build()
        val post = browserRequest(loginForm, loginForm.toString())
            .post(body)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("Origin", "https://api.librus.pl")
            .header("x-baner", bannerHeader())
            .build()
        val next: HttpUrl = client.newCall(post).execute().use { response ->
            val location = response.header("Location")
            val text = response.body?.string().orEmpty()
            log("POST ${describe(loginForm)} → ${response.code}${location?.let { " → ${describeLocation(loginForm, it)}" }.orEmpty()}")
            if (response.code == 503) throw LibrusException(LibrusErrorKind.MAINTENANCE, "oauth 503")
            if (location != null) {
                loginForm.resolve(location)
            } else {
                when (val result = LibrusParser.parseSynergiaLogin(text)) {
                    is SynergiaLoginResult.Continue -> loginForm.resolve(result.goTo)
                    is SynergiaLoginResult.Error -> {
                        log("login result: ${result.kind}")
                        throw LibrusException(result.kind, "synergia login")
                    }
                }
            } ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "no continuation")
        }

        // 5: dalsze przekierowania (2FA → kod → synergia.librus.pl) ustawiają ciasteczka sesji.
        var hopUrl = next
        referer = loginForm.toString()
        for (hop in 0 until MAX_REDIRECTS) {
            if (hopUrl.host != "api.librus.pl" && hopUrl.host != "synergia.librus.pl") {
                throw LibrusException(LibrusErrorKind.UNEXPECTED, "unexpected host ${hopUrl.host}")
            }
            val location = client.newCall(browserRequest(hopUrl, referer).build()).execute().use { response ->
                val loc = response.header("Location")
                log("GET ${describe(hopUrl)} → ${response.code}${loc?.let { " → ${describeLocation(hopUrl, it)}" }.orEmpty()}")
                loc
            } ?: break
            referer = hopUrl.toString()
            hopUrl = hopUrl.resolve(location) ?: break
        }

        val cookies = jar.loadForRequest(GATEWAY_URL.toHttpUrl())
        log("synergia cookies: ${cookies.map { it.name }}")
        if (cookies.none { it.name == "DZIENNIKSID" }) throw LibrusException(LibrusErrorKind.UNEXPECTED, "no synergia session")
        cookies.joinToString("; ") { "${it.name}=${it.value}" }
    }

    /**
     * Podtrzymanie sesji Synergii (jak robi to strona): zwraca nagłówek `Cookie`
     * z ewentualnie odświeżonymi ciasteczkami. 401/403 = sesja wygasła.
     */
    suspend fun refreshSynergia(cookieHeader: String): String = io {
        val request = Request.Builder()
            .url(SYNERGIA_REFRESH_URL)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Cookie", cookieHeader)
            .build()
        http.newCall(request).execute().use { response ->
            val location = response.header("Location")
            log("GET ${describe(request.url)} → ${response.code}${location?.let { " → ${describeLocation(request.url, it)}" }.orEmpty()}")
            // Wygasła sesja: błąd albo przekierowanie z powrotem na stronę logowania.
            if (response.code == 401 || response.code == 403 || (response.code in 300..399 && location?.contains("loguj") == true)) {
                throw LibrusException(LibrusErrorKind.SESSION_EXPIRED, "refreshToken ${response.code}")
            }
            val cookies = LinkedHashMap<String, String>()
            cookieHeader.split(";").forEach { part ->
                val pair = part.trim().split("=", limit = 2)
                if (pair.size == 2) cookies[pair[0]] = pair[1]
            }
            response.headers("Set-Cookie").forEach { set ->
                val pair = set.substringBefore(";").split("=", limit = 2)
                if (pair.size == 2 && pair[1].isNotEmpty() && pair[1] != "deleted") cookies[pair[0].trim()] = pair[1]
            }
            cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }
    }

    private fun browserRequest(url: HttpUrl, referer: String?): Request.Builder =
        Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .apply { referer?.let { header("Referer", it) } }

    /** Nagłówek „x-baner” jak w formularzu Librusa: losowa liczba i czas, znaki przesunięte o 20. */
    private fun bannerHeader(): String =
        ("${(Math.random() * 1_000_000).toInt()}${System.currentTimeMillis()}")
            .map { (it.code + 20).toChar() }
            .joinToString("_")

    private sealed interface Step {
        data class Code(val code: String) : Step
        data class Page(val url: HttpUrl, val html: String) : Step
    }

    /** Idzie za przekierowaniami, aż dostanie stronę HTML albo przekierowanie do aplikacji z kodem. */
    private fun walk(client: OkHttpClient, start: HttpUrl, referer: String?): Step {
        var url = start
        repeat(MAX_REDIRECTS) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("X-Requested-With", X_REQUESTED_WITH)
                .apply { referer?.let { header("Referer", it) } }
                .build()
            client.newCall(request).execute().use { response ->
                val location = response.header("Location")
                log("GET ${describe(url)} → ${response.code}${location?.let { " → ${describeLocation(url, it)}" }.orEmpty()}")
                if (location != null) {
                    if (location.startsWith(REDIRECT_URL)) return Step.Code(codeFrom(location))
                    if ("rejected_client" in location) throw LibrusException(LibrusErrorKind.UNEXPECTED, "rejected_client")
                    url = url.resolve(location) ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "bad redirect")
                    return@use
                }
                if (response.code == 503) throw LibrusException(LibrusErrorKind.MAINTENANCE, "portal 503")
                return Step.Page(url, response.body?.string().orEmpty())
            }
        }
        throw LibrusException(LibrusErrorKind.UNEXPECTED, "too many redirects")
    }

    private fun submitLogin(client: OkHttpClient, page: Step.Page, email: String, password: String): String {
        PortalHtml.detectError(page.html, afterSubmit = false)?.let { throw LibrusException(it, "login page") }
        val form = PortalHtml.parseLoginForm(page.html)
        val action = form.action?.let { page.url.resolve(it) } ?: LOGIN_URL.toHttpUrl()
        log(
            "login form: action=${describe(action)} csrf=${form.csrfToken != null} " +
                "password field=${PortalHtml.hasPasswordField(page.html)} hidden=${form.hiddenFields.keys}",
        )

        val body = FormBody.Builder().apply {
            form.hiddenFields.forEach { (name, value) -> if (name != "email" && name != "password") add(name, value) }
            add("email", email)
            add("password", password)
        }.build()
        val request = Request.Builder()
            .url(action)
            .post(body)
            .header("User-Agent", userAgent)
            .header("X-Requested-With", X_REQUESTED_WITH)
            .header("Referer", page.url.toString())
            .apply { form.csrfToken?.let { header("X-CSRF-TOKEN", it) } }
            .build()

        client.newCall(request).execute().use { response ->
            val location = response.header("Location")
            log("POST ${describe(action)} → ${response.code}${location?.let { " → ${describeLocation(action, it)}" }.orEmpty()}")
            if (location != null) {
                if (location.startsWith(REDIRECT_URL)) return codeFrom(location)
                val next = action.resolve(location) ?: throw LibrusException(LibrusErrorKind.UNEXPECTED, "bad redirect")
                return finishLogin(walk(client, next, referer = page.url.toString()))
            }
            val text = response.body?.string().orEmpty()
            PortalHtml.detectError(text, afterSubmit = true)?.let {
                logAlerts(text)
                throw LibrusException(it, "after login ${response.code}")
            }
            if (response.code == 503) throw LibrusException(LibrusErrorKind.MAINTENANCE, "portal 503")
            if (response.code in 400..499) {
                logAlerts(text)
                throw LibrusException(LibrusErrorKind.WRONG_CREDENTIALS, "login ${response.code}")
            }
        }
        // Tak jak oficjalna aplikacja: po zalogowaniu ponownie prosimy o autoryzację.
        return finishLogin(walk(client, AUTHORIZE_URL.toHttpUrl(), referer = page.url.toString()))
    }

    private fun finishLogin(step: Step): String = when (step) {
        is Step.Code -> step.code
        is Step.Page -> {
            logAlerts(step.html)
            val kind = PortalHtml.detectError(step.html, afterSubmit = true)
                ?: if (PortalHtml.hasPasswordField(step.html)) LibrusErrorKind.WRONG_CREDENTIALS else LibrusErrorKind.UNEXPECTED
            throw LibrusException(kind, "no authorization code (${describe(step.url)})")
        }
    }

    private fun codeFrom(location: String): String {
        PortalHtml.extractCode(location)?.let { return it }
        if ("command=close" in location) throw LibrusException(LibrusErrorKind.MAINTENANCE, "command=close")
        throw LibrusException(LibrusErrorKind.UNEXPECTED, "app redirect without code")
    }

    private fun requestTokens(body: FormBody): PortalTokens {
        val request = Request.Builder()
            .url(TOKEN_URL)
            .post(body)
            .header("User-Agent", userAgent)
            .header("X-Requested-With", X_REQUESTED_WITH)
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            log("POST ${describe(request.url)} → ${response.code}")
            if (response.code == 200) return LibrusParser.parseTokens(text, System.currentTimeMillis())
            throw LibrusException(LibrusParser.parseTokenError(text), "token ${response.code}")
        }
    }

    // ---------- konta uczniów ----------

    suspend fun accounts(portalToken: String): List<SynergiaAccount> = io {
        LibrusParser.parseAccounts(portalGet(portalToken, "v3/SynergiaAccounts"))
    }

    /** Konto ucznia ze świeżym tokenem do API (token ważny kilka godzin). */
    suspend fun freshAccount(portalToken: String, login: String): SynergiaAccount = io {
        LibrusParser.parseAccount(portalGet(portalToken, "v3/SynergiaAccounts/fresh/$login"))
    }

    private fun portalGet(token: String, path: String): String {
        val url = PORTAL_API.toHttpUrl().newBuilder().addPathSegments(path).build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            log("GET ${describe(url).substringBefore("/fresh/")}${if ("/fresh/" in url.encodedPath) "/fresh/…" else ""} → ${response.code}")
            if (response.code == 200) return text
            throw LibrusParser.parsePortalError(response.code, text)
        }
    }

    // ---------- plan lekcji ----------

    suspend fun me(auth: ApiAuth): String? = io { LibrusParser.parseMe(apiGet(auth, "Me")) }

    suspend fun luckyNumber(auth: ApiAuth) = io { LibrusParser.parseLuckyNumber(apiGet(auth, "LuckyNumbers")) }

    /** Klasa ucznia, np. „4Tc”. */
    suspend fun studentClass(auth: ApiAuth): String? = io { LibrusParser.parseClass(apiGet(auth, "Classes")) }

    suspend fun dictionaries(auth: ApiAuth): Dictionaries = io {
        Dictionaries(
            subjects = optionalDictionary { LibrusParser.parseSubjects(apiGet(auth, "Subjects")) },
            teachers = optionalDictionary { LibrusParser.parseUsers(apiGet(auth, "Users")) },
            classrooms = optionalDictionary { LibrusParser.parseClassrooms(apiGet(auth, "Classrooms")) },
        )
    }

    suspend fun timetable(auth: ApiAuth, weekStart: LocalDate, dictionaries: Dictionaries) = io {
        LibrusParser.parseTimetable(apiGet(auth, "Timetables?weekStart=$weekStart"), dictionaries)
    }

    /** Cała frekwencja ucznia z bieżącego roku szkolnego (3 zapytania: typy, lekcje, wpisy). */
    suspend fun attendance(auth: ApiAuth, subjects: Map<String, String>) = io {
        val types = LibrusParser.parseAttendanceTypes(apiGet(auth, "Attendances/Types"))
        val lessonSubjects = optionalDictionary { LibrusParser.parseLessonSubjects(apiGet(auth, "Lessons")) }
        LibrusParser.parseAttendances(apiGet(auth, "Attendances"), types, lessonSubjects, subjects)
    }

    /**
     * Oceny z bieżącego roku (3 zapytania: kategorie, komentarze, oceny). Bez kategorii nie wiadomo, jakie
     * są wagi i które oceny liczą się do średniej. Przy [requireCategories] ich brak jest więc błędem
     * i zostają ostatnio pobrane oceny, zamiast nowych z błędną średnią.
     */
    suspend fun grades(auth: ApiAuth, dictionaries: Dictionaries, requireCategories: Boolean) = io {
        val categories = optionalDictionary { LibrusParser.parseGradeCategories(apiGet(auth, "Grades/Categories")) }
        if (requireCategories && categories.isEmpty()) throw LibrusException(LibrusErrorKind.UNEXPECTED, "no grade categories")
        val comments = optionalDictionary { LibrusParser.parseGradeComments(apiGet(auth, "Grades/Comments")) }
        LibrusParser.parseGrades(apiGet(auth, "Grades"), categories, comments, dictionaries.subjects, dictionaries.teachers)
    }

    /** Terminarz klasy: sprawdziany, kartkówki i inne wpisy (2 zapytania: kategorie, wpisy). */
    suspend fun events(auth: ApiAuth, dictionaries: Dictionaries) = io {
        val categories = optionalDictionary { LibrusParser.parseEventCategories(apiGet(auth, "HomeWorks/Categories")) }
        LibrusParser.parseEvents(apiGet(auth, "HomeWorks"), categories, dictionaries.subjects)
    }

    /** Brak słownika (np. szkoła ukrywa listę sal)nie przerywa synchronizacji — zostaną same identyfikatory. */
    private inline fun <T> optionalDictionary(load: () -> Map<String, T>): Map<String, T> =
        try {
            load()
        } catch (e: LibrusException) {
            if (e.kind != LibrusErrorKind.UNEXPECTED) throw e
            emptyMap()
        }

    private fun apiGet(auth: ApiAuth, pathAndQuery: String): String {
        val request = when (auth) {
            is ApiAuth.Bearer -> Request.Builder()
                .url("$API_URL/$pathAndQuery")
                .header("User-Agent", userAgent)
                .header("Authorization", "Bearer ${auth.token}")
            is ApiAuth.SynergiaCookies -> Request.Builder()
                .url("$GATEWAY_URL/$pathAndQuery")
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Cookie", auth.cookieHeader)
        }.build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            // Do logu tylko adres, kod i nazwy głównych pól JSON-a (bez wartości) — do diagnozy.
            log("GET ${describe(request.url)} → ${response.code} ${LibrusParser.topLevelKeys(text)}")
            if (response.code == 200) return text
            if (auth is ApiAuth.SynergiaCookies && (response.code == 401 || response.code == 403)) {
                throw LibrusException(LibrusErrorKind.SESSION_EXPIRED, "gateway ${response.code}")
            }
            throw LibrusParser.parseApiError(response.code, text)
        }
    }

    // ---------- pomocnicze ----------

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: LibrusException) {
            log("error ${e.message}")
            throw e
        } catch (e: IOException) {
            log("network error ${e.javaClass.simpleName}")
            throw LibrusException(LibrusErrorKind.NETWORK, e.javaClass.simpleName, e)
        } catch (e: SerializationException) {
            log("bad JSON ${e.javaClass.simpleName}")
            throw LibrusException(LibrusErrorKind.UNEXPECTED, "bad JSON", e)
        } catch (e: IllegalArgumentException) {
            log("bad response ${e.javaClass.simpleName}")
            throw LibrusException(LibrusErrorKind.UNEXPECTED, "bad response", e)
        }
    }

    private fun logAlerts(html: String) {
        PortalHtml.alertTexts(html).forEach { log("page message: $it") }
    }

    private fun describe(url: HttpUrl) = "${url.host}${url.encodedPath}"

    private fun describeLocation(base: HttpUrl, location: String): String = when {
        location.startsWith(REDIRECT_URL) ->
            "app://librus(" + (if ("code=" in location) "code" else location.substringAfter("?", "")) + ")"
        else -> base.resolve(location)?.let(::describe) ?: "?"
    }

    /** Ciasteczka tylko na czas jednego logowania (sesja formularza i CSRF). */
    private class MemoryCookieJar : CookieJar {
        private val cookies = mutableListOf<Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(this.cookies) {
            cookies.forEach { new ->
                this.cookies.removeAll { it.name == new.name && it.domain == new.domain && it.path == new.path }
                this.cookies.add(new)
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(cookies) {
            cookies.removeAll { it.expiresAt < System.currentTimeMillis() }
            cookies.filter { it.matches(url) }
        }
    }

    companion object {
        const val CLIENT_ID = "VaItV6oRutdo8fnjJwysnTjVlvaswf52ZqmXsJGP"
        const val REDIRECT_URL = "app://librus"
        const val AUTHORIZE_URL = "https://portal.librus.pl/konto-librus/redirect/dru"
        const val LOGIN_URL = "https://portal.librus.pl/konto-librus/login/action"
        const val TOKEN_URL = "https://portal.librus.pl/oauth2/access_token"
        const val PORTAL_API = "https://portal.librus.pl/api"
        const val API_URL = "https://api.librus.pl/2.0"
        const val SYNERGIA_LOGIN_URL = "https://synergia.librus.pl/loguj/portalRodzina"
        const val SYNERGIA_REFRESH_URL = "https://synergia.librus.pl/refreshToken"
        const val GATEWAY_URL = "https://synergia.librus.pl/gateway/api/2.0"
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        const val X_REQUESTED_WITH = "pl.librus.synergiaDru2"
        private const val MAX_REDIRECTS = 12
    }
}
