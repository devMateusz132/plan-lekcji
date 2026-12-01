package pl.planlekcji.librus

import java.net.URLDecoder

/** Formularz logowania wyciągnięty ze strony portal.librus.pl. */
data class LoginForm(
    val action: String?,
    val csrfToken: String?,
    val hiddenFields: Map<String, String>,
)

/**
 * Proste parsowanie HTML portalu Librus (bez biblioteki): token CSRF, ukryte pola formularza,
 * adres formularza i rozpoznawanie typowych komunikatów o błędach.
 */
object PortalHtml {
    private val metaTag = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val inputTag = Regex("<input\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val formTag = Regex("<form\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val codeParam = Regex("[?&]code=([^&#]+)")
    private val alertBlock = Regex(
        """<(div|p|span|li)\b[^>]*class\s*=\s*"[^"]*(?:alert|error|invalid)[^"]*"[^>]*>(.*?)</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    fun parseLoginForm(html: String): LoginForm {
        val hidden = inputTag.findAll(html)
            .map { it.value }
            .filter { attr(it, "type").equals("hidden", ignoreCase = true) }
            .mapNotNull { tag -> attr(tag, "name")?.let { it to (attr(tag, "value") ?: "") } }
            .toMap()
        val csrf = metaTag.findAll(html)
            .map { it.value }
            .firstOrNull { attr(it, "name").equals("csrf-token", ignoreCase = true) }
            ?.let { attr(it, "content") }
            ?: hidden["_token"]
            ?: hidden["_csrf_token"]
        val action = formTag.findAll(html)
            .map { it.value }
            .firstOrNull { tag -> tag.lowercase().let { "login" in it && "post" in it } }
            ?.let { attr(it, "action") }
        return LoginForm(action, csrf, hidden)
    }

    fun hasPasswordField(html: String): Boolean =
        inputTag.findAll(html).any { attr(it.value, "type").equals("password", ignoreCase = true) }

    /**
     * Rozpoznaje błąd na stronie. Captcha jest sprawdzana tylko po wysłaniu formularza,
     * bo sama strona logowania może zawierać skrypt reCAPTCHA na wszelki wypadek.
     */
    fun detectError(html: String, afterSubmit: Boolean): LibrusErrorKind? {
        val text = html.lowercase()
        return when {
            afterSubmit && ("robotem" in text || "captchavalidate" in text || "g-recaptcha-response" in text) ->
                LibrusErrorKind.CAPTCHA
            "sesja logowania wygasła" in text -> LibrusErrorKind.SESSION_EXPIRED
            "podany adres e-mail jest nieprawidłowy" in text ||
                "nieprawidłowy login lub hasło" in text ||
                "nieprawidłowy e-mail lub hasło" in text ||
                "nieprawidłowe dane logowania" in text ||
                "upewnij się, że nie" in text -> LibrusErrorKind.WRONG_CREDENTIALS
            "przerwa techniczna" in text -> LibrusErrorKind.MAINTENANCE
            else -> null
        }
    }

    /** Kod autoryzacji z przekierowania `app://librus?code=...`. */
    fun extractCode(location: String): String? {
        if (!location.startsWith(LibrusClient.REDIRECT_URL)) return null
        val raw = codeParam.find(location)?.groupValues?.get(1) ?: return null
        return URLDecoder.decode(raw, "UTF-8")
    }

    /** Teksty komunikatów (alert/error) ze strony — tylko do logów diagnostycznych. */
    fun alertTexts(html: String): List<String> =
        alertBlock.findAll(html)
            .map { decodeEntities(it.groupValues[2].replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .map { it.take(160) }
            .distinct()
            .take(5)
            .toList()

    internal fun attr(tag: String, name: String): String? {
        val match = Regex("""(?<![\w-])$name\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE).find(tag)
            ?: return null
        val value = match.groups[1]?.value ?: match.groups[2]?.value ?: ""
        return decodeEntities(value)
    }

    private fun decodeEntities(s: String): String = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
}
