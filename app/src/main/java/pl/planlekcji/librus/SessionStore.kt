package pl.planlekcji.librus

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Zalogowana sesja. Hasła nie przechowujemy — tylko tokeny konta Librus,
 * które pozwalają odświeżać dostęp bez ponownego logowania.
 */
data class LibrusSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    val accountLogin: String,
    val studentName: String?,
    val mode: LoginMode = LoginMode.PORTAL,
)

/**
 * PORTAL — konto Librus (e-mail): token portalu, z którego bierzemy token konta ucznia.
 * SYNERGIA — login Synergii (np. 1234567u): token od razu do API z planem.
 */
enum class LoginMode { PORTAL, SYNERGIA }

/** Sesja zapisana w SharedPreferences, zaszyfrowana kluczem AES z Android Keystore (klucz nie opuszcza telefonu). */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("librus_session", Context.MODE_PRIVATE)
    private val cipher = KeystoreCipher("plan_lekcji_librus_session")
    private val state = MutableStateFlow(load())
    val session: StateFlow<LibrusSession?> = state.asStateFlow()

    @Synchronized
    fun save(session: LibrusSession) {
        val plain = buildJsonObject {
            put("access", session.accessToken)
            put("refresh", session.refreshToken)
            put("expires", session.expiresAtMillis)
            put("login", session.accountLogin)
            session.studentName?.let { put("name", it) }
            put("mode", session.mode.name)
        }.toString()
        prefs.edit().putString(KEY, cipher.encrypt(plain)).apply()
        state.value = session
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY).apply()
        state.value = null
    }

    private fun load(): LibrusSession? {
        val encrypted = prefs.getString(KEY, null) ?: return null
        val plain = cipher.decrypt(encrypted) ?: return null
        return runCatching {
            val obj = Json.parseToJsonElement(plain) as JsonObject
            LibrusSession(
                accessToken = obj.getValue("access").jsonPrimitive.content,
                refreshToken = obj.getValue("refresh").jsonPrimitive.content,
                expiresAtMillis = obj.getValue("expires").jsonPrimitive.longOrNull ?: 0L,
                accountLogin = obj.getValue("login").jsonPrimitive.content,
                studentName = obj["name"]?.jsonPrimitive?.contentOrNull,
                // Sesje z wersji przed 0.6.1 nie mają trybu — to zawsze było logowanie e-mailem.
                mode = obj["mode"]?.jsonPrimitive?.contentOrNull
                    ?.let { runCatching { LoginMode.valueOf(it) }.getOrNull() }
                    ?: LoginMode.PORTAL,
            )
        }.getOrNull()
    }

    private companion object {
        const val KEY = "session"
    }
}

/** Szyfrowanie AES-256-GCM kluczem z Android Keystore (klucz nie opuszcza telefonu, osobny dla każdego [alias]). */
internal class KeystoreCipher(private val alias: String) {
    private val transformation = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(transformation).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return encode(cipher.iv) + ":" + encode(encrypted)
    }

    /** Null, gdy nie da się odszyfrować (np. klucz usunięty) — wtedy po prostu trzeba zalogować się ponownie. */
    fun decrypt(stored: String): String? = runCatching {
        val (iv, data) = stored.split(":", limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(transformation).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        }
        String(cipher.doFinal(data), Charsets.UTF_8)
    }.getOrNull()

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
