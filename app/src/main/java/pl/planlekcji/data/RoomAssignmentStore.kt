package pl.planlekcji.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.planlekcji.domain.RoomAssignments

/**
 * Sale przypisane do przedmiotów: nazwa przedmiotu (tak jak w Librusie) - sala, np. „Fizyka” - „F1-110”.
 * Trzymane osobno od planu, więc przetrwają każdą synchronizację i wylogowanie.
 */
class RoomAssignmentStore(context: Context) {
    private val prefs = context.getSharedPreferences("room_assignments", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val assignments: StateFlow<Map<String, String>> = state.asStateFlow()

    /** Przypisuje salę do przedmiotu; pusta sala usuwa przypisanie. */
    @Synchronized
    fun set(subject: String, room: String) {
        val name = subject.trim()
        val value = RoomAssignments.normalizeRoom(room)
        // Ten sam przedmiot mógł być zapisany z inną wielkością liter - zostaje jeden wpis.
        val stale = state.value.keys.filter { RoomAssignments.key(it) == RoomAssignments.key(name) }
        val editor = prefs.edit()
        stale.forEach { editor.remove(it) }
        if (value != null) editor.putString(name, value)
        editor.apply()
        state.value = state.value.filterKeys { it !in stale } + listOfNotNull(value?.let { name to it })
    }

    private fun load(): Map<String, String> =
        prefs.all.mapNotNull { (subject, room) -> (room as? String)?.let { subject to it } }.toMap()
}
