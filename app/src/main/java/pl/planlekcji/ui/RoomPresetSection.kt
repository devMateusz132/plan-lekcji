package pl.planlekcji.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.data.RoomPresetState
import pl.planlekcji.domain.RoomPresets
import pl.planlekcji.domain.TimeFormat
import pl.planlekcji.widget.WidgetRefresher
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Ustawienia - „Sale”: rozpiska sal klasy pobierana z GitHuba (presets/<klasa>.json).
 * Klasę bierzemy z Librusa, a grupę wnioskujemy z lekcji grupowych w planie ucznia.
 */
@Composable
fun RoomPresetSection() {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val state by app.roomPresets.state.collectAsStateWithLifecycle()
    val session by app.sessionStore.session.collectAsStateWithLifecycle()
    val monday = remember { LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    val lessons by remember { app.repository.observeLibrusLessons(monday, monday.plusDays(13)) }
        .collectAsStateWithLifecycle(emptyList())
    val group = remember(state.preset, lessons) { state.preset?.let { RoomPresets.detectGroup(lessons, it) } }
    var refreshing by remember { mutableStateOf(false) }

    Text(stringResource(R.string.rooms_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.rooms_preset), style = MaterialTheme.typography.titleMedium)
                    Text(
                        statusText(state, group),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.unsupported || (state.error != null && state.preset == null)) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Switch(
                    checked = state.enabled,
                    onCheckedChange = {
                        app.roomPresets.setEnabled(it)
                        WidgetRefresher.refreshAsync(app) // widgety, przypomnienia i lekcja na żywo z nowymi salami
                    },
                )
            }
            Text(
                stringResource(R.string.rooms_preset_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (state.error != null && state.preset != null) {
                Text(
                    stringResource(R.string.rooms_error, state.error!!),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(
                    state.presetCheckedAtMillis?.let { stringResource(R.string.rooms_checked, formatSyncTime(it)) } ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    enabled = session != null && !refreshing,
                    onClick = {
                        refreshing = true
                        // W zakresie aplikacji: wyjście z ustawień nie przerywa synchronizacji.
                        app.appScope.launch {
                            try {
                                app.librusSync.sync(forcePreset = true)
                            } finally {
                                refreshing = false
                            }
                        }
                    },
                ) { Text(stringResource(if (refreshing) R.string.rooms_refreshing else R.string.rooms_refresh)) }
            }
        }
    }
}

@Composable
private fun statusText(state: RoomPresetState, group: Int?): String {
    val className = state.className ?: return stringResource(R.string.rooms_class_unknown)
    if (state.unsupported) return stringResource(R.string.rooms_class_unsupported, className)
    val preset = state.preset
        ?: return state.error?.let { stringResource(R.string.rooms_error, it) } ?: stringResource(R.string.rooms_not_loaded)
    val updated = runCatching { TimeFormat.dayAndMonth(LocalDate.parse(preset.updated)) }.getOrDefault(preset.updated)
    return listOfNotNull(
        stringResource(R.string.rooms_class, className),
        group?.let { stringResource(R.string.rooms_group, it) },
        stringResource(R.string.rooms_updated, updated),
    ).joinToString(" · ")
}
