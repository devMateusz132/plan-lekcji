package pl.planlekcji.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.planlekcji.domain.LuckyNumber
import java.time.LocalDate

/** Ostatni szczęśliwy numerek pobrany z Librusa (zostaje na telefonie, działa bez internetu). */
class LuckyNumberStore(context: Context) {
    private val prefs = context.getSharedPreferences("lucky_number", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val luckyNumber: StateFlow<LuckyNumber?> = state.asStateFlow()

    fun save(lucky: LuckyNumber) {
        prefs.edit().putInt(KEY_NUMBER, lucky.number).putLong(KEY_DAY, lucky.day.toEpochDay()).apply()
        state.value = lucky
    }

    fun clear() {
        prefs.edit().clear().apply()
        state.value = null
    }

    private fun load(): LuckyNumber? {
        if (!prefs.contains(KEY_NUMBER) || !prefs.contains(KEY_DAY)) return null
        return LuckyNumber(prefs.getInt(KEY_NUMBER, 0), LocalDate.ofEpochDay(prefs.getLong(KEY_DAY, 0L)))
    }

    private companion object {
        const val KEY_NUMBER = "number"
        const val KEY_DAY = "day"
    }
}
