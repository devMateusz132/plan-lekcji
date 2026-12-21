package pl.planlekcji.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.notify.NotificationSettings
import pl.planlekcji.notify.Notifications
import pl.planlekcji.widget.BellAlarm
import pl.planlekcji.widget.WidgetRefresher

@Composable
fun SettingsRoute(contentPadding: PaddingValues, onOpenAccount: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PlanLekcjiApp
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val session by app.sessionStore.session.collectAsStateWithLifecycle()
    val syncStatus by app.syncStatus.status.collectAsStateWithLifecycle()

    // Po powrocie z ustawień systemu sprawdzamy ponownie zgody.
    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeCount++
        onPauseOrDispose { }
    }
    val canNotify by produceState(Notifications.canPost(context), resumeCount) { value = Notifications.canPost(context) }
    val exactAlarms by produceState(BellAlarm.canScheduleExact(context), resumeCount) { value = BellAlarm.canScheduleExact(context) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        resumeCount++
        WidgetRefresher.refreshAsync(app)
    }

    fun change(transform: (NotificationSettings) -> NotificationSettings) {
        val before = app.settings.settings.value
        app.settings.update(transform)
        val after = app.settings.settings.value
        val turnedOn = (!before.changes && after.changes) || (!before.reminders && after.reminders) || (!before.live && after.live) ||
            (!before.grades && after.grades) || (!before.events && after.events) || (!before.eventReminders && after.eventReminders) ||
            (!before.attendance && after.attendance)
        if (turnedOn && !Notifications.canPost(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.settings.permissionAsked = true
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        WidgetRefresher.refreshAsync(app) // przelicza przypomnienia i powiadomienie na żywo
    }

    run {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .snowScroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
                Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium)
            }

            // Konto Librus — przejście do logowania / wylogowania.
            Surface(
                onClick = onOpenAccount,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                    Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.account_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = session?.let { (it.studentName ?: it.accountLogin) + " · " + syncStatusText(syncStatus) }
                                ?: stringResource(R.string.account_row_logged_out),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }

            ThemePicker()

            RoomPresetSection()

            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

            val anyOn = settings.changes || settings.reminders || settings.live || settings.grades || settings.events || settings.attendance
            if (anyOn && !canNotify) {
                Warning(stringResource(R.string.notifications_blocked), stringResource(R.string.open_settings)) {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }
            }

            SettingSwitch(
                title = stringResource(R.string.setting_changes),
                description = stringResource(R.string.setting_changes_description),
                checked = settings.changes,
                onChange = { on -> change { it.copy(changes = on) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_reminders),
                description = stringResource(R.string.setting_reminders_description),
                checked = settings.reminders,
                onChange = { on -> change { it.copy(reminders = on) } },
            )
            if (settings.reminders) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
                    listOf(3, 5, 10).forEach { minutes ->
                        FilterChip(
                            selected = settings.reminderMinutes == minutes,
                            onClick = { change { it.copy(reminderMinutes = minutes) } },
                            label = { Text(stringResource(R.string.minutes_before, minutes)) },
                        )
                    }
                }
                if (!exactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Warning(stringResource(R.string.reminders_may_be_late), stringResource(R.string.exact_alarm_button)) {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${context.packageName}")),
                        )
                    }
                }
            }
            SettingSwitch(
                title = stringResource(R.string.setting_live),
                description = stringResource(R.string.setting_live_description),
                checked = settings.live,
                onChange = { on -> change { it.copy(live = on) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_grades),
                description = stringResource(R.string.setting_grades_description),
                checked = settings.grades,
                onChange = { on -> change { it.copy(grades = on) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_events),
                description = stringResource(R.string.setting_events_description),
                checked = settings.events,
                onChange = { on -> change { it.copy(events = on) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_event_reminders),
                description = stringResource(R.string.setting_event_reminders_description),
                checked = settings.eventReminders,
                onChange = { on -> change { it.copy(eventReminders = on) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_attendance),
                description = stringResource(R.string.setting_attendance_description),
                checked = settings.attendance,
                onChange = { on -> change { it.copy(attendance = on) } },
            )

            Text(stringResource(R.string.settings_sync_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            SettingSwitch(
                title = stringResource(R.string.setting_quick_sync),
                description = stringResource(R.string.setting_quick_sync_description),
                checked = settings.quickSync,
                onChange = { on -> change { it.copy(quickSync = on) } },
            )
            if (settings.quickSync && !exactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Warning(stringResource(R.string.quick_sync_may_be_late), stringResource(R.string.exact_alarm_button)) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${context.packageName}")),
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            UpdateSection()
        }
    }
}

/** Zębatka w nagłówku ekranów, która otwiera ustawienia. */
@Composable
fun SettingsIconButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
    }
}

@Composable
private fun SettingSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Warning(text: String, action: String, onAction: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) { Text(action) }
        }
    }
}
