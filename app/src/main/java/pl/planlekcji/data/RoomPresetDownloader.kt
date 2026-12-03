package pl.planlekcji.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.planlekcji.BuildConfig
import pl.planlekcji.domain.PresetFormatException
import pl.planlekcji.domain.RoomPreset
import pl.planlekcji.domain.RoomPresets
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Pobiera rozpiskę sal klasy z repozytorium aplikacji: presets/<klasa>.json na gałęzi main.
 * Zmiana pliku na GitHubie trafia do aplikacji bez wydawania nowej wersji.
 */
class RoomPresetDownloader(private val log: (String) -> Unit = {}) {

    sealed interface Result {
        data class Loaded(val text: String, val preset: RoomPreset) : Result
        /** Na GitHubie nie ma pliku dla tej klasy. */
        data object Missing : Result
        data class Failed(val reason: String) : Result
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun download(className: String): Result = withContext(Dispatchers.IO) {
        val file = URLEncoder.encode(className.filterNot(Char::isWhitespace), "UTF-8").replace("+", "%20")
        val url = "https://raw.githubusercontent.com/${BuildConfig.GITHUB_REPO}/main/presets/$file.json"
        val request = Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build()
        try {
            http.newCall(request).execute().use { response ->
                log("GET presets/$file.json → ${response.code}")
                when (response.code) {
                    200 -> {
                        val text = response.body?.string().orEmpty()
                        val preset = RoomPresets.parse(text)
                        if (RoomPresets.classKey(preset.className) != RoomPresets.classKey(className)) {
                            Result.Failed("plik jest dla klasy ${preset.className}")
                        } else {
                            Result.Loaded(text, preset)
                        }
                    }
                    404 -> Result.Missing
                    else -> Result.Failed("GitHub odpowiedział kodem ${response.code}")
                }
            }
        } catch (e: PresetFormatException) {
            Result.Failed("błąd w pliku: ${e.message}")
        } catch (e: IOException) {
            Result.Failed("brak połączenia z GitHubem")
        }
    }
}
