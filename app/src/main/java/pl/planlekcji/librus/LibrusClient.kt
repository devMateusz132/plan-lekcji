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

    suspend fun me(apiToken: String): String? = io { LibrusParser.parseMe(apiGet(apiToken, "Me")) }

    suspend fun dictionaries(apiToken: String): Dictionaries = io {
        Dictionaries(
            subjects = optionalDictionary { LibrusParser.parseSubjects(apiGet(apiToken, "Subjects")) },
            teachers = optionalDictionary { LibrusParser.parseUsers(apiGet(apiToken, "Users")) },
            classrooms = optionalDictionary { LibrusParser.parseClassrooms(apiGet(apiToken, "Classrooms")) },
        )
    }

    suspend fun timetable(apiToken: String, weekStart: LocalDate, dictionaries: Dictionaries) = io {
        LibrusParser.parseTimetable(apiGet(apiToken, "Timetables?weekStart=$weekStart"), dictionaries)
    }

    /** Brak słownika (np. szkoła ukrywa listę sal) nie przerywa synchronizacji — zostaną same identyfikatory. */
    private inline fun optionalDictionary(load: () -> Map<String, String>): Map<String, String> =
        try {
            load()
        } catch (e: LibrusException) {
            if (e.kind != LibrusErrorKind.UNEXPECTED) throw e
            emptyMap()
        }

    private fun apiGet(token: String, pathAndQuery: String): String {
        val request = Request.Builder()
            .url("$API_URL/$pathAndQuery")
            .header("User-Agent", userAgent)
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            log("GET ${describe(request.url)} → ${response.code}")
            if (response.code == 200) return text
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
        const val X_REQUESTED_WITH = "pl.librus.synergiaDru2"
        private const val MAX_REDIRECTS = 12
    }
}
