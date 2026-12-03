package pl.planlekcji.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.planlekcji.domain.RoomPreset
import pl.planlekcji.domain.RoomPresets

/** Stan rozpiski sal widoczny w ustawieniach. */
data class RoomPresetState(
    /** Klasa ucznia z Librusa, np. „4Tc” (null, dopóki synchronizacja jej nie pobierze). */
    val className: String? = null,
    val classCheckedAtMillis: Long? = null,
    /** Ostatnio pobrana rozpiska (kopia na telefonie, działa bez internetu). */
    val preset: RoomPreset? = null,
    val presetCheckedAtMillis: Long? = null,
    /** Na GitHubie nie ma rozpiski dla tej klasy. */
    val unsupported: Boolean = false,
    /** Opis ostatniego błędu pobierania rozpiski (null, gdy się udało). */
    val error: String? = null,
    /** Przełącznik „Sale z rozpiski” w ustawieniach. */
    val enabled: Boolean = true,
) {
    /** Rozpiska nakładana na plan: włączona i dla klasy ucznia. */
    val active: RoomPreset?
        get() = preset.takeIf {
            enabled && it != null && className != null && RoomPresets.classKey(it.className) == RoomPresets.classKey(className)
        }
}

/** Klasa ucznia i rozpiska sal pobrana z GitHuba, trzymane w SharedPreferences. */
class RoomPresetStore(context: Context) {
    private val prefs = context.getSharedPreferences("room_preset", Context.MODE_PRIVATE)
    private var presetText: String? = prefs.getString(KEY_PRESET, null)
    private val mutableState = MutableStateFlow(load())
    val state: StateFlow<RoomPresetState> = mutableState.asStateFlow()

    @Synchronized
    fun classChecked(className: String, atMillis: Long) {
        val current = mutableState.value
        val changed = current.className?.let(RoomPresets::classKey) != RoomPresets.classKey(className)
        save(
            current.copy(
                className = className,
                classCheckedAtMillis = atMillis,
                // Inna klasa: stara rozpiska i „niewspierana” przestają obowiązywać.
                preset = if (changed) null else current.preset,
                presetCheckedAtMillis = if (changed) null else current.presetCheckedAtMillis,
                unsupported = if (changed) false else current.unsupported,
                error = if (changed) null else current.error,
            ),
        )
    }

    /** Pobrana rozpiska; [text] to surowy JSON, zapisywany, żeby po restarcie wczytać go tym samym parserem. */
    @Synchronized
    fun presetDownloaded(text: String, preset: RoomPreset, atMillis: Long) {
        presetText = text
        save(mutableState.value.copy(preset = preset, presetCheckedAtMillis = atMillis, unsupported = false, error = null))
    }

    @Synchronized
    fun presetMissing(atMillis: Long) =
        save(mutableState.value.copy(preset = null, presetCheckedAtMillis = atMillis, unsupported = true, error = null))

    /** Błąd pobierania: zostaje poprzednia rozpiska. */
    @Synchronized
    fun presetFailed(error: String, atMillis: Long) =
        save(mutableState.value.copy(presetCheckedAtMillis = atMillis, error = error))

    @Synchronized
    fun setEnabled(enabled: Boolean) = save(mutableState.value.copy(enabled = enabled))

    /** Wylogowanie: klasa i rozpiska należą do konta, przełącznik zostaje. */
    @Synchronized
    fun clear() = save(RoomPresetState(enabled = mutableState.value.enabled))

    private fun save(state: RoomPresetState) {
        prefs.edit()
            .putString(KEY_CLASS, state.className)
            .putLong(KEY_CLASS_AT, state.classCheckedAtMillis ?: 0L)
            .putString(KEY_PRESET, state.preset?.let { presetText })
            .putLong(KEY_PRESET_AT, state.presetCheckedAtMillis ?: 0L)
            .putBoolean(KEY_UNSUPPORTED, state.unsupported)
            .putString(KEY_ERROR, state.error)
            .putBoolean(KEY_ENABLED, state.enabled)
            .apply()
        mutableState.value = state
    }

    private fun load(): RoomPresetState {
        val text = prefs.getString(KEY_PRESET, null)
        return RoomPresetState(
            className = prefs.getString(KEY_CLASS, null),
            classCheckedAtMillis = prefs.getLong(KEY_CLASS_AT, 0L).takeIf { it > 0 },
            preset = text?.let { runCatching { RoomPresets.parse(it) }.getOrNull() },
            presetCheckedAtMillis = prefs.getLong(KEY_PRESET_AT, 0L).takeIf { it > 0 },
            unsupported = prefs.getBoolean(KEY_UNSUPPORTED, false),
            error = prefs.getString(KEY_ERROR, null),
            enabled = prefs.getBoolean(KEY_ENABLED, true),
        )
    }

    private companion object {
        const val KEY_CLASS = "class_name"
        const val KEY_CLASS_AT = "class_checked_at"
        const val KEY_PRESET = "preset_json"
        const val KEY_PRESET_AT = "preset_checked_at"
        const val KEY_UNSUPPORTED = "unsupported"
        const val KEY_ERROR = "error"
        const val KEY_ENABLED = "enabled"
    }
}
