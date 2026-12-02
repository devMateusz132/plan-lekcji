package pl.planlekcji.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.planlekcji.BuildConfig
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: GitHubRelease) : UpdateState
    data class Downloading(val release: GitHubRelease, val progress: Float?) : UpdateState
    data class Installing(val release: GitHubRelease) : UpdateState
    data class Failed(val reason: UpdateError, val release: GitHubRelease? = null) : UpdateState
}

enum class UpdateError { NETWORK, BAD_RELEASE, BAD_APK, INSTALL_BLOCKED, INSTALL_FAILED }

/**
 * Aktualizacje z GitHub Releases: sprawdza najnowsze wydanie, pobiera APK i przekazuje go
 * systemowemu instalatorowi. Android sam pilnuje, żeby aktualizacja była podpisana
 * tym samym kluczem co zainstalowana aplikacja — podrobionego APK nie zainstaluje.
 */
class AppUpdater(private val context: Context) {
    private val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updates: StateFlow<UpdateState> = state.asStateFlow()

    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    val enabled: Boolean get() = BuildConfig.UPDATES_ENABLED && !BuildConfig.GITHUB_REPO.startsWith("OWNER/")

    /**
     * Wersja, przy której ktoś wybrał „Później” — okno nie wraca do końca tej sesji aplikacji
     * (zostaje karta na ekranie „Dziś”). Po ponownym uruchomieniu pytamy znowu.
     */
    private val dismissed = MutableStateFlow<String?>(null)
    val dismissedVersion: StateFlow<String?> = dismissed.asStateFlow()

    fun dismissPrompt(version: String) {
        dismissed.value = version
    }

    /** Sprawdzenie przy wejściu do aplikacji (najwyżej co [CHECK_EVERY_MILLIS], żeby nie męczyć GitHuba). */
    suspend fun checkIfDue() {
        if (!enabled) return
        val checkedRecently = System.currentTimeMillis() - prefs.getLong(KEY_LAST_CHECK, 0) < CHECK_EVERY_MILLIS
        when {
            !checkedRecently -> check()
            // Nie pytamy GitHuba ponownie, ale pokazujemy znalezioną wcześniej wersję.
            state.value is UpdateState.Idle -> restoreKnownRelease()
        }
    }

    suspend fun check() {
        if (!enabled) return
        if (state.value is UpdateState.Downloading || state.value is UpdateState.Installing) return
        state.value = UpdateState.Checking
        state.value = try {
            val release = withContext(Dispatchers.IO) { fetchLatest() }
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            if (release != null && AppVersion.isNewer(release.version, BuildConfig.VERSION_NAME)) {
                remember(release)
                UpdateState.Available(release)
            } else {
                forget()
                UpdateState.UpToDate
            }
        } catch (e: IOException) {
            UpdateState.Failed(UpdateError.NETWORK)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateState.Failed(UpdateError.BAD_RELEASE)
        }
    }

    /** Czy system pozwala tej aplikacji instalować aktualizacje (jednorazowa zgoda użytkownika). */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    suspend fun downloadAndInstall(release: GitHubRelease) {
        if (!canInstall()) {
            state.value = UpdateState.Failed(UpdateError.INSTALL_BLOCKED, release)
            return
        }
        state.value = UpdateState.Downloading(release, null)
        val apk = File(context.cacheDir, "update.apk")
        try {
            withContext(Dispatchers.IO) {
                download(release, apk)
                verify(apk)
                install(apk)
            }
            state.value = UpdateState.Installing(release)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            state.value = UpdateState.Failed(UpdateError.NETWORK, release)
        } catch (e: BadApkException) {
            state.value = UpdateState.Failed(UpdateError.BAD_APK, release)
        } catch (e: Exception) {
            state.value = UpdateState.Failed(UpdateError.INSTALL_FAILED, release)
        } finally {
            apk.delete()
        }
    }

    /** Wynik od instalatora: anulowanie albo błąd wraca jako stan „dostępna” z komunikatem. */
    fun onInstallFinished(success: Boolean) {
        val release = when (val current = state.value) {
            is UpdateState.Installing -> current.release
            is UpdateState.Downloading -> current.release
            else -> null
        }
        state.value = when {
            success -> UpdateState.Idle // nowa wersja i tak zaraz zastąpi ten proces
            release != null -> UpdateState.Failed(UpdateError.INSTALL_FAILED, release)
            else -> UpdateState.Idle
        }
    }

    private fun fetchLatest(): GitHubRelease? {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "PlanLekcji/${BuildConfig.VERSION_NAME}")
            .build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return null // jeszcze brak wydań
            if (!response.isSuccessful) throw IOException("GitHub ${response.code}")
            return GitHubReleases.parseLatest(response.body?.string().orEmpty())
        }
    }

    private fun download(release: GitHubRelease, target: File) {
        val request = Request.Builder().url(release.apkUrl).header("User-Agent", "PlanLekcji/${BuildConfig.VERSION_NAME}").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("download ${response.code}")
            // Przekierowanie mogło nas zaprowadzić gdzie indziej — dalej tylko serwery GitHuba.
            if (!GitHubReleases.isTrustedUrl(response.request.url.toString())) throw BadApkException()
            val body = response.body ?: throw IOException("empty body")
            val total = body.contentLength().takeIf { it > 0 } ?: release.apkSize.takeIf { it > 0 }
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReported = -1
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total != null) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                state.value = UpdateState.Downloading(release, done.toFloat() / total)
                            }
                        }
                    }
                }
            }
        }
    }

    /** To musi być ta sama aplikacja w nowszej wersji. Podpis sprawdzi już sam Android. */
    private fun verify(apk: File) {
        val info = context.packageManager.getPackageArchiveInfo(apk.path, 0) ?: throw BadApkException()
        if (info.packageName != context.packageName) throw BadApkException()
        @Suppress("DEPRECATION")
        val newCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        if (newCode <= BuildConfig.VERSION_CODE) throw BadApkException()
    }

    private fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("update.apk", 0, apk.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val callback = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, InstallResultReceiver::class.java).setAction(InstallResultReceiver.ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(callback.intentSender)
        }
    }

    private fun remember(release: GitHubRelease) {
        prefs.edit()
            .putString(KEY_VERSION, release.version)
            .putString(KEY_NOTES, release.notes)
            .putString(KEY_URL, release.apkUrl)
            .putLong(KEY_SIZE, release.apkSize)
            .putString(KEY_PAGE, release.pageUrl)
            .apply()
    }

    private fun forget() {
        prefs.edit().remove(KEY_VERSION).remove(KEY_NOTES).remove(KEY_URL).remove(KEY_SIZE).remove(KEY_PAGE).apply()
    }

    private fun restoreKnownRelease() {
        val version = prefs.getString(KEY_VERSION, null) ?: return
        val url = prefs.getString(KEY_URL, null) ?: return
        if (!AppVersion.isNewer(version, BuildConfig.VERSION_NAME) || !GitHubReleases.isTrustedUrl(url)) {
            forget()
            return
        }
        state.value = UpdateState.Available(
            GitHubRelease(
                version = version,
                notes = prefs.getString(KEY_NOTES, "").orEmpty(),
                apkUrl = url,
                apkSize = prefs.getLong(KEY_SIZE, -1),
                pageUrl = prefs.getString(KEY_PAGE, "").orEmpty(),
            ),
        )
    }

    private class BadApkException : Exception()

    private companion object {
        const val CHECK_EVERY_MILLIS = 15 * 60 * 1000L
        const val KEY_LAST_CHECK = "last_check"
        const val KEY_VERSION = "version"
        const val KEY_NOTES = "notes"
        const val KEY_URL = "url"
        const val KEY_SIZE = "size"
        const val KEY_PAGE = "page"
    }
}
