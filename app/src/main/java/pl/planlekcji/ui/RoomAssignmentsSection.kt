package pl.planlekcji.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.data.SubjectRoom
import pl.planlekcji.domain.RoomAssignments
import pl.planlekcji.domain.SubjectRooms
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.widget.WidgetRefresher
import java.text.Collator
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * Jeden wiersz listy: przedmiot, sale przypisane w ustawieniach, dni, w które przedmiot jest w planie,
 * i sale, które na te dni podaje Librus.
 */
private data class SubjectRow(
    val subject: String,
    val assigned: SubjectRooms?,
    val days: List<DayOfWeek>,
    val librusRooms: List<String>,
    val librusByDay: Map<DayOfWeek, List<String>>,
)

/**
 * Ustawienia - „Sale przedmiotów”: uczeń przypisuje salę do przedmiotu (np. 107 albo F1-110),
 * jedną na cały tydzień albo osobno na każdy dzień, w który przedmiot jest w planie.
 * Przypisana sala pokazuje się w planie, widgetach i powiadomieniach zamiast sali z Librusa.
 */
@Composable
fun RoomAssignmentsSection() {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val assignments by app.roomAssignments.assignments.collectAsStateWithLifecycle()
    val subjectRooms by remember { app.repository.observeSubjectRooms() }.collectAsStateWithLifecycle(emptyList())
    val rows = remember(assignments, subjectRooms) { buildRows(subjectRooms, assignments) }
    val suggestions = remember(assignments, subjectRooms) {
        (subjectRooms.mapNotNull { it.room } + assignments.values.flatMap { listOfNotNull(it.everyDay) + it.byDay.values })
            .mapNotNull(RoomAssignments::normalizeRoom)
            .distinct()
            .sortedWith(RoomAssignments.roomOrder)
    }

    var expanded by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    Text(stringResource(R.string.rooms_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Surface(
        onClick = { expanded = !expanded },
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.rooms_row), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (rows.isEmpty()) {
                            stringResource(R.string.rooms_no_subjects)
                        } else {
                            stringResource(R.string.rooms_assigned_count, rows.count { it.assigned != null }, rows.size)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
            }
            AnimatedVisibility(visible = expanded && rows.isNotEmpty()) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        stringResource(R.string.rooms_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    rows.forEachIndexed { index, row ->
                        if (index > 0) HorizontalDivider()
                        SubjectRoomRow(row) { editing = row.subject }
                    }
                }
            }
        }
    }

    val editedRow = editing?.let { name -> rows.firstOrNull { it.subject == name } }
    if (editedRow != null) {
        RoomDialog(
            row = editedRow,
            suggestions = suggestions,
            onDismiss = { editing = null },
            onSave = { rooms ->
                app.roomAssignments.set(editedRow.subject, rooms)
                WidgetRefresher.refreshAsync(app) // widgety, przypomnienia i lekcja na żywo z nową salą
                editing = null
            },
        )
    }
}

@Composable
private fun SubjectRoomRow(row: SubjectRow, onClick: () -> Unit) {
    val assigned = row.assigned
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
            Text(row.subject, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
            val (text, assignedColor) = when {
                assigned != null && assigned.byDay.isNotEmpty() -> byDaySummary(assigned) to true
                assigned?.everyDay != null -> stringResource(R.string.room, assigned.everyDay) to true
                row.librusRooms.isNotEmpty() -> stringResource(R.string.rooms_from_librus, row.librusRooms.joinToString(", ")) to false
                else -> stringResource(R.string.rooms_none) to false
            }
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (assignedColor) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomDialog(row: SubjectRow, suggestions: List<String>, onDismiss: () -> Unit, onSave: (SubjectRooms) -> Unit) {
    val assigned = row.assigned ?: SubjectRooms()
    var perDay by rememberSaveable(row.subject) { mutableStateOf(assigned.byDay.isNotEmpty()) }
    var everyDay by rememberSaveable(row.subject) { mutableStateOf(assigned.everyDay ?: "") }
    // Po włączeniu „różnych sal” dni startują z dotychczasowej sali na cały tydzień.
    val dayTexts = remember(row.subject) {
        mutableStateMapOf<DayOfWeek, String>().apply {
            row.days.forEach { put(it, assigned.byDay[it] ?: assigned.everyDay ?: "") }
        }
    }
    // Pole, do którego trafia sala wybrana z podpowiedzi (null oznacza salę na cały tydzień).
    var focused by remember(row.subject) { mutableStateOf<DayOfWeek?>(null) }
    val canSplit = row.days.size > 1 || assigned.byDay.isNotEmpty()

    fun result(): SubjectRooms =
        if (perDay) {
            SubjectRooms(byDay = dayTexts.mapNotNull { (day, text) -> RoomAssignments.normalizeRoom(text)?.let { day to it } }.toMap())
        } else {
            SubjectRooms(everyDay = RoomAssignments.normalizeRoom(everyDay))
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(row.subject) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (canSplit) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.rooms_per_day), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(checked = perDay, onCheckedChange = { on ->
                            perDay = on
                            focused = if (on) row.days.firstOrNull() else null
                        })
                    }
                }
                if (perDay) {
                    row.days.forEach { day ->
                        RoomField(
                            value = dayTexts[day] ?: "",
                            onValueChange = { dayTexts[day] = it },
                            label = TimeFormat.dayName(day),
                            hint = row.librusByDay[day]?.let { stringResource(R.string.rooms_from_librus, it.joinToString(", ")) },
                            onFocus = { focused = day },
                        )
                    }
                } else {
                    if (row.librusRooms.isNotEmpty()) {
                        Text(
                            stringResource(R.string.rooms_from_librus, row.librusRooms.joinToString(", ")),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    RoomField(
                        value = everyDay,
                        onValueChange = { everyDay = it },
                        label = stringResource(R.string.rooms_field),
                        hint = stringResource(R.string.rooms_field_hint),
                        onFocus = { focused = null },
                    )
                }
                if (suggestions.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val target = focused?.takeIf { perDay }
                        val current = if (target != null) dayTexts[target] ?: "" else everyDay
                        suggestions.forEach { room ->
                            FilterChip(
                                selected = current.trim() == room,
                                onClick = { if (target != null) dayTexts[target] = room else everyDay = room },
                                label = { Text(room) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(result()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                if (row.assigned != null) {
                    TextButton(onClick = { onSave(SubjectRooms()) }) { Text(stringResource(R.string.rooms_remove)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun RoomField(value: String, onValueChange: (String) -> Unit, label: String, hint: String?, onFocus: () -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(MAX_ROOM_LENGTH)) },
        label = { Text(label) },
        placeholder = hint?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
    )
}

/** „pon. 107 · śr. 207 · pt. 305”, a na końcu sala na pozostałe dni, jeśli jest. */
@Composable
private fun byDaySummary(rooms: SubjectRooms): String {
    val days = rooms.byDay.entries.sortedBy { it.key }.joinToString(" · ") { (day, room) -> "${shortDay(day)} $room" }
    return rooms.everyDay?.let { days + " · " + stringResource(R.string.rooms_other_days, it) } ?: days
}

private fun shortDay(day: DayOfWeek): String =
    day.getDisplayName(TextStyle.SHORT_STANDALONE, POLISH).trimEnd('.') + "."

/** Przedmioty z planu plus te, które mają przypisaną salę, a akurat nie ma ich w pobranych tygodniach. */
private fun buildRows(subjectRooms: List<SubjectRoom>, assignments: Map<String, SubjectRooms>): List<SubjectRow> {
    val assignedByKey = assignments.entries.associate { (subject, rooms) -> RoomAssignments.key(subject) to (subject to rooms) }
    val fromPlan = subjectRooms.groupBy { RoomAssignments.key(it.subject) }
    val keys = (fromPlan.keys + assignedByKey.keys).filter { it.isNotEmpty() }
    val collator = Collator.getInstance(POLISH)
    fun rooms(rows: List<SubjectRoom>) =
        rows.mapNotNull { it.room?.trim()?.takeIf(String::isNotEmpty) }.distinct().sortedWith(RoomAssignments.roomOrder)
    return keys.map { key ->
        val planRows = fromPlan[key].orEmpty()
        val assigned = assignedByKey[key]?.second
        SubjectRow(
            subject = planRows.firstOrNull()?.subject?.trim() ?: assignedByKey.getValue(key).first,
            assigned = assigned,
            days = (planRows.map { it.dayOfWeek } + assigned?.byDay?.keys.orEmpty()).distinct().sorted(),
            librusRooms = rooms(planRows),
            librusByDay = planRows.groupBy { it.dayOfWeek }.mapValues { (_, rows) -> rooms(rows) }.filterValues { it.isNotEmpty() },
        )
    }.sortedWith(compareBy(collator) { it.subject })
}

private val POLISH: Locale = Locale.forLanguageTag("pl")
private const val MAX_ROOM_LENGTH = 16
