package pl.planlekcji.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.planlekcji.domain.RoomAssignments
import pl.planlekcji.domain.SubjectRooms
import java.time.DayOfWeek

/**
 * Sale przypisane do przedmiotów, np. „Fizyka” - „F1-110”, albo osobno na dni tygodnia.
 * Trzymane osobno od planu, więc przetrwają każdą synchronizację i wylogowanie.
 *
 * Plik „room_assignments” (przedmiot - sala na każdy dzień) jest z wersji 0.7.3 i zostaje bez zmian;
 * sale na konkretne dni leżą w „room_assignments_days” pod kluczem „<numer dnia>|<przedmiot>”.
 */
class RoomAssignmentStore(context: Context) {
    private val everyDayPrefs = context.getSharedPreferences("room_assignments", Context.MODE_PRIVATE)
    private val byDayPrefs = context.getSharedPreferences("room_assignments_days", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val assignments: StateFlow<Map<String, SubjectRooms>> = state.asStateFlow()

    /** Zastępuje wszystkie sale przedmiotu; puste [rooms] usuwa przypisanie. */
    @Synchronized
    fun set(subject: String, rooms: SubjectRooms) {
        val name = subject.trim()
        val key = RoomAssignments.key(name)
        // Ten sam przedmiot mógł być zapisany z inną wielkością liter - zostaje jeden wpis.
        val everyDay = everyDayPrefs.edit()
        everyDayPrefs.all.keys.filter { RoomAssignments.key(it) == key }.forEach { everyDay.remove(it) }
        rooms.everyDay?.let { everyDay.putString(name, it) }
        everyDay.apply()

        val byDay = byDayPrefs.edit()
        byDayPrefs.all.keys.filter { parseDayKey(it)?.second?.let(RoomAssignments::key) == key }.forEach { byDay.remove(it) }
        rooms.byDay.forEach { (day, room) -> byDay.putString("${day.value}|$name", room) }
        byDay.apply()

        state.value = state.value.filterKeys { RoomAssignments.key(it) != key } +
            listOfNotNull((name to rooms).takeUnless { rooms.isEmpty })
    }

    private fun load(): Map<String, SubjectRooms> {
        val everyDay = everyDayPrefs.all.mapNotNull { (subject, room) -> (room as? String)?.let { subject to it } }.toMap()
        val byDay = byDayPrefs.all.entries
            .mapNotNull { (key, room) -> parseDayKey(key)?.let { (day, subject) -> (room as? String)?.let { Triple(subject, day, it) } } }
            .groupBy({ it.first }, { it.second to it.third })
            .mapValues { (_, days) -> days.toMap() }
        return (everyDay.keys + byDay.keys).associateWith { SubjectRooms(everyDay[it], byDay[it].orEmpty()) }
    }

    private fun parseDayKey(key: String): Pair<DayOfWeek, String>? {
        val day = key.substringBefore('|', "").toIntOrNull()?.takeIf { it in 1..7 } ?: return null
        return DayOfWeek.of(day) to key.substringAfter('|')
    }
}
