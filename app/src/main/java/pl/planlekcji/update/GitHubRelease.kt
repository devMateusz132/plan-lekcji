package pl.planlekcji.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Wydanie z GitHub Releases z plikiem APK. */
data class GitHubRelease(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    val pageUrl: String,
)

object GitHubReleases {
    private val json = Json { ignoreUnknownKeys = true }

    /** APK pobieramy tylko z GitHuba, przez HTTPS. */
    private val allowedHosts = setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")

    /**
     * Odpowiedź `GET /repos/{owner}/{repo}/releases/latest`. Null, gdy wydanie jest szkicem,
     * wersją testową albo nie ma w nim pliku APK.
     */
    fun parseLatest(body: String): GitHubRelease? {
        val root = json.parseToJsonElement(body) as? JsonObject ?: return null
        if (root.bool("draft") || root.bool("prerelease")) return null
        val tag = root.str("tag_name") ?: return null
        val apk = (root["assets"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.str("name")?.endsWith(".apk", ignoreCase = true) == true }
            ?: return null
        val url = apk.str("browser_download_url")?.takeIf(::isTrustedUrl) ?: return null
        return GitHubRelease(
            version = AppVersion.normalize(tag),
            notes = root.str("body").orEmpty().trim(),
            apkUrl = url,
            apkSize = apk.long("size") ?: -1,
            pageUrl = root.str("html_url").orEmpty(),
        )
    }

    fun isTrustedUrl(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val host = url.removePrefix("https://").substringBefore('/').substringBefore(':').lowercase()
        return host in allowedHosts
    }

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.long(key: String) = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false
}

object AppVersion {
    /** „v1.2.3” → „1.2.3”, „1.2.3-debug” → „1.2.3”. */
    fun normalize(version: String): String = version.trim().removePrefix("v").removePrefix("V").substringBefore('-')

    /** Czy [candidate] jest nowsza od [current] (porównanie liczbowe: 0.10.0 > 0.9.0). */
    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0

    fun compare(a: String, b: String): Int {
        val left = parts(a)
        val right = parts(b)
        for (i in 0 until maxOf(left.size, right.size)) {
            val diff = left.getOrElse(i) { 0 } - right.getOrElse(i) { 0 }
            if (diff != 0) return diff
        }
        return 0
    }

    private fun parts(version: String): List<Int> = normalize(version).split('.').map { it.toIntOrNull() ?: 0 }
}
