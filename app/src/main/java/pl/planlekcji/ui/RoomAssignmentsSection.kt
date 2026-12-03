package pl.planlekcji.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import pl.planlekcji.widget.WidgetRefresher
import java.text.Collator
import java.util.Locale

/** Jeden wiersz listy: przedmiot, sala przypisana w ustawieniach i sale, które podaje Librus. */
private data class SubjectRow(val subject: String, val assigned: String?, val librusRooms: List<String>)

/**
 * Ustawienia - „Sale przedmiotów”: uczeń przypisuje salę do przedmiotu (np. 107 albo F1-110).
 * Przypisana sala pokazuje się w planie, widgetach i powiadomieniach zamiast sali z Librusa.
 */
@Composable
fun RoomAssignmentsSection() {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val assignments by app.roomAssignments.assignments.collectAsStateWithLifecycle()
    val subjectRooms by remember { app.repository.observeSubjectRooms() }.collectAsStateWithLifecycle(emptyList())
    val rows = remember(assignments, subjectRooms) { buildRows(subjectRooms, assignments) }
    val suggestions = remember(assignments, subjectRooms) {
        (subjectRooms.mapNotNull { it.room } + assignments.values)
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
            onSave = { room ->
                app.roomAssignments.set(editedRow.subject, room)
                WidgetRefresher.refreshAsync(app) // widgety, przypomnienia i lekcja na żywo z nową salą
                editing = null
            },
        )
    }
}

@Composable
private fun SubjectRoomRow(row: SubjectRow, onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
            Text(row.subject, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
            when {
                row.assigned != null -> Text(
                    stringResource(R.string.room, row.assigned),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                row.librusRooms.isNotEmpty() -> Text(
                    stringResource(R.string.rooms_from_librus, row.librusRooms.joinToString(", ")),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Text(
                    stringResource(R.string.rooms_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomDialog(row: SubjectRow, suggestions: List<String>, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable(row.subject) { mutableStateOf(row.assigned ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(row.subject) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (row.librusRooms.isNotEmpty()) {
                    Text(
                        stringResource(R.string.rooms_from_librus, row.librusRooms.joinToString(", ")),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(MAX_ROOM_LENGTH) },
                    label = { Text(stringResource(R.string.rooms_field)) },
                    placeholder = { Text(stringResource(R.string.rooms_field_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(text) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (suggestions.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestions.forEach { room ->
                            FilterChip(
                                selected = text.trim() == room,
                                onClick = { text = room },
                                label = { Text(room) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                if (row.assigned != null) {
                    TextButton(onClick = { onSave("") }) { Text(stringResource(R.string.rooms_remove)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** Przedmioty z planu plus te, które mają przypisaną salę, a akurat nie ma ich w pobranych tygodniach. */
private fun buildRows(subjectRooms: List<SubjectRoom>, assignments: Map<String, String>): List<SubjectRow> {
    val assignedByKey = assignments.entries.associate { (subject, room) -> RoomAssignments.key(subject) to (subject to room) }
    val fromPlan = subjectRooms.groupBy { RoomAssignments.key(it.subject) }
    val keys = (fromPlan.keys + assignedByKey.keys).filter { it.isNotEmpty() }
    val collator = Collator.getInstance(Locale.forLanguageTag("pl"))
    return keys.map { key ->
        val planRows = fromPlan[key].orEmpty()
        SubjectRow(
            subject = planRows.firstOrNull()?.subject?.trim() ?: assignedByKey.getValue(key).first,
            assigned = assignedByKey[key]?.second,
            librusRooms = planRows.mapNotNull { it.room?.trim()?.takeIf(String::isNotEmpty) }.distinct().sortedWith(RoomAssignments.roomOrder),
        )
    }.sortedWith(compareBy(collator) { it.subject })
}

private const val MAX_ROOM_LENGTH = 16
