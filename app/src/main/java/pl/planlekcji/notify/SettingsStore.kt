package pl.planlekcji.notify

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NotificationSettings(
    /** Powiadomienie o zastępstwach, odwołanych lekcjach i zmianach sal po synchronizacji. */
    val changes: Boolean = true,
    /** „Za 5 min: Fizyka, sala 104”. */
    val reminders: Boolean = false,
    val reminderMinutes: Int = 5,
    /** Stałe powiadomienie z odliczaniem do dzwonka w czasie lekcji. */
    val live: Boolean = false,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        NotificationSettings(
            changes = prefs.getBoolean(KEY_CHANGES, true),
            reminders = prefs.getBoolean(KEY_REMINDERS, false),
            reminderMinutes = prefs.getInt(KEY_REMINDER_MINUTES, 5),
            live = prefs.getBoolean(KEY_LIVE, false),
        ),
    )
    val settings: StateFlow<NotificationSettings> = state.asStateFlow()

    @Synchronized
    fun update(transform: (NotificationSettings) -> NotificationSettings) {
        val new = transform(state.value)
        prefs.edit()
            .putBoolean(KEY_CHANGES, new.changes)
            .putBoolean(KEY_REMINDERS, new.reminders)
            .putInt(KEY_REMINDER_MINUTES, new.reminderMinutes)
            .putBoolean(KEY_LIVE, new.live)
            .apply()
        state.value = new
    }

    private val themeState = MutableStateFlow(
        runCatching { AppTheme.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(AppTheme.SYSTEM),
    )
    val theme: StateFlow<AppTheme> = themeState.asStateFlow()

    fun setTheme(theme: AppTheme) {
        prefs.edit().putString(KEY_THEME, theme.name).apply()
        themeState.value = theme
    }

    /** Zakładka „Tydzień” obraca ekran do poziomu (więcej miejsca na tabelę). */
    private val weekLandscapeState = MutableStateFlow(prefs.getBoolean(KEY_WEEK_LANDSCAPE, true))
    val weekLandscape: StateFlow<Boolean> = weekLandscapeState.asStateFlow()

    fun setWeekLandscape(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEEK_LANDSCAPE, enabled).apply()
        weekLandscapeState.value = enabled
    }

    /** Czy już raz pytaliśmy o zgodę na powiadomienia (żeby nie męczyć przy każdym otwarciu). */
    var permissionAsked: Boolean
        get() = prefs.getBoolean(KEY_PERMISSION_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_PERMISSION_ASKED, value).apply()

    private companion object {
        const val KEY_CHANGES = "notify_changes"
        const val KEY_REMINDERS = "notify_reminders"
        const val KEY_REMINDER_MINUTES = "reminder_minutes"
        const val KEY_LIVE = "notify_live"
        const val KEY_PERMISSION_ASKED = "permission_asked"
        const val KEY_THEME = "theme"
        const val KEY_WEEK_LANDSCAPE = "week_landscape"
    }
}

/** Wygląd aplikacji. Dwa pierwsze idą za jasnym/ciemnym trybem telefonu, AMOLED jest zawsze ciemny. */
enum class AppTheme { SYSTEM, NAVY_CORAL, AMOLED }
