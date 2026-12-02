package pl.planlekcji.librus

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class SavedCredentials(val identifier: String, val password: String)

/**
 * „Zapamiętaj logowanie”: login i hasło do Librusa, żeby aplikacja mogła sama zalogować się
 * ponownie, gdy Librus zakończy sesję.
 *
 * Bezpieczeństwo: dane są szyfrowane AES-256-GCM kluczem z Android Keystore (osobnym niż klucz
 * sesji). Klucz nie opuszcza telefonu i nie da się go odczytać; w pliku aplikacji leży tylko
 * szyfrogram. Kopia zapasowa aplikacji jest wyłączona, więc dane nie trafiają do chmury.
 * Zapisujemy wyłącznie na wyraźną zgodę (pole „Zapamiętaj logowanie”).
 */
class CredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences("librus_credentials", Context.MODE_PRIVATE)
    private val cipher = KeystoreCipher("plan_lekcji_librus_credentials")
    private val state = MutableStateFlow(prefs.contains(KEY))

    /** Czy logowanie jest zapamiętane (do pokazania w ustawieniach konta). */
    val saved: StateFlow<Boolean> = state.asStateFlow()

    @Synchronized
    fun save(credentials: SavedCredentials) {
        val plain = buildJsonObject {
            put("id", credentials.identifier)
            put("pw", credentials.password)
        }.toString()
        prefs.edit().putString(KEY, cipher.encrypt(plain)).apply()
        state.value = true
    }

    /** Null, gdy nic nie zapamiętano albo nie da się odszyfrować (np. po przywróceniu telefonu). */
    @Synchronized
    fun load(): SavedCredentials? {
        val encrypted = prefs.getString(KEY, null) ?: return null
        val plain = cipher.decrypt(encrypted) ?: return null.also { clear() }
        return runCatching {
            val obj = Json.parseToJsonElement(plain) as JsonObject
            SavedCredentials(obj.getValue("id").jsonPrimitive.content, obj.getValue("pw").jsonPrimitive.content)
        }.getOrNull()
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY).apply()
        state.value = false
    }

    private companion object {
        const val KEY = "credentials"
    }
}
