package pl.planlekcji.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.planlekcji.BuildConfig
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.update.GitHubRelease
import pl.planlekcji.update.UpdateError
import pl.planlekcji.update.UpdateState

private fun releaseOf(state: UpdateState): GitHubRelease? = when (state) {
    is UpdateState.Available -> state.release
    is UpdateState.Downloading -> state.release
    is UpdateState.Installing -> state.release
    is UpdateState.Failed -> state.release
    else -> null
}

/**
 * Okno „Dostępna aktualizacja” — pojawia się od razu po wejściu do aplikacji, gdy na GitHubie
 * jest nowsza wersja. Gdy nie ma, nic się nie pokazuje. „Później” chowa okno do następnego
 * uruchomienia (karta na ekranie „Dziś” zostaje).
 */
@Composable
fun UpdateDialog() {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val state by app.updater.updates.collectAsStateWithLifecycle()
    val dismissed by app.updater.dismissedVersion.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val release = releaseOf(state) ?: return
    if (release.version == dismissed) return

    val busy = state is UpdateState.Downloading
    val later = { app.updater.dismissPrompt(release.version) }
    val download: () -> Unit = { scope.launch { app.updater.downloadAndInstall(release) } }

    AlertDialog(
        onDismissRequest = { if (!busy) later() },
        icon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
        title = { Text(stringResource(R.string.update_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.update_dialog_text, release.version, BuildConfig.VERSION_NAME))
                if (release.notes.isNotBlank()) {
                    Text(
                        release.notes.take(800),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
                when (val s = state) {
                    is UpdateState.Downloading -> {
                        val progress = s.progress
                        if (progress != null) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    is UpdateState.Installing -> Text(stringResource(R.string.installing), style = MaterialTheme.typography.bodyMedium)
                    is UpdateState.Failed -> {
                        Text(updateErrorText(s.reason), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        if (s.reason == UpdateError.INSTALL_BLOCKED) {
                            OutlinedButton(onClick = { app.updater.openInstallPermissionSettings() }) {
                                Text(stringResource(R.string.allow_installing))
                            }
                        }
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (val s = state) {
                is UpdateState.Downloading -> TextButton(onClick = {}, enabled = false) {
                    val percent = s.progress?.let { " ${(it * 100).toInt()}%" }.orEmpty()
                    Text(stringResource(R.string.downloading) + percent)
                }
                is UpdateState.Installing -> TextButton(onClick = later) { Text(stringResource(R.string.close)) }
                is UpdateState.Failed -> Button(onClick = download) { Text(stringResource(R.string.try_again)) }
                else -> Button(onClick = download) { Text(stringResource(R.string.download_and_install)) }
            }
        },
        dismissButton = {
            if (!busy && state !is UpdateState.Installing) {
                TextButton(onClick = later) { Text(stringResource(R.string.later)) }
            }
        },
    )
}

/** Karta „Dostępna nowa wersja” na ekranie głównym (tylko gdy jest co pokazać). */
@Composable
fun UpdateBanner() {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val state by app.updater.updates.collectAsStateWithLifecycle()
    val release = when (val s = state) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.Installing -> s.release
        is UpdateState.Failed -> s.release
        else -> null
    } ?: return

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.update_available, release.version), style = MaterialTheme.typography.titleSmall)
            if (release.notes.isNotBlank()) {
                Text(release.notes.take(300), style = MaterialTheme.typography.bodySmall, maxLines = 6)
            }
            UpdateActions(state, release)
        }
    }
}

/** Sekcja „Aktualizacje” w ustawieniach: wersja, ręczne sprawdzenie, instalacja. */
@Composable
fun UpdateSection() {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val state by app.updater.updates.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.updates_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.current_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!app.updater.enabled) {
            Text(stringResource(R.string.updates_disabled), style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        val release = (state as? UpdateState.Available)?.release
            ?: (state as? UpdateState.Downloading)?.release
            ?: (state as? UpdateState.Installing)?.release
            ?: (state as? UpdateState.Failed)?.release
        when {
            release != null -> {
                Text(stringResource(R.string.update_available, release.version), style = MaterialTheme.typography.bodyMedium)
                UpdateActions(state, release)
            }
            else -> {
                when (val s = state) {
                    UpdateState.UpToDate -> Text(stringResource(R.string.up_to_date), style = MaterialTheme.typography.bodyMedium)
                    is UpdateState.Failed -> Text(
                        updateErrorText(s.reason),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    else -> Unit
                }
                OutlinedButton(
                    onClick = { scope.launch { app.updater.check() } },
                    enabled = state != UpdateState.Checking,
                ) {
                    Text(stringResource(if (state == UpdateState.Checking) R.string.checking else R.string.check_updates))
                }
            }
        }
    }
}

@Composable
private fun UpdateActions(state: UpdateState, release: GitHubRelease) {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val scope = rememberCoroutineScope()
    when (state) {
        is UpdateState.Downloading -> {
            Text(stringResource(R.string.downloading), style = MaterialTheme.typography.bodySmall)
            val progress = state.progress
            if (progress != null) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        is UpdateState.Installing -> Text(stringResource(R.string.installing), style = MaterialTheme.typography.bodySmall)
        else -> {
            (state as? UpdateState.Failed)?.let {
                Text(updateErrorText(it.reason), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if ((state as? UpdateState.Failed)?.reason == UpdateError.INSTALL_BLOCKED) {
                    Button(onClick = { app.updater.openInstallPermissionSettings() }) {
                        Text(stringResource(R.string.allow_installing))
                    }
                    TextButton(onClick = { scope.launch { app.updater.downloadAndInstall(release) } }) {
                        Text(stringResource(R.string.try_again))
                    }
                } else {
                    Button(onClick = { scope.launch { app.updater.downloadAndInstall(release) } }) {
                        Text(stringResource(R.string.download_and_install))
                    }
                }
            }
        }
    }
}

@Composable
private fun updateErrorText(error: UpdateError): String = stringResource(
    when (error) {
        UpdateError.NETWORK -> R.string.update_error_network
        UpdateError.BAD_RELEASE -> R.string.update_error_bad_release
        UpdateError.BAD_APK -> R.string.update_error_bad_apk
        UpdateError.INSTALL_BLOCKED -> R.string.update_error_install_blocked
        UpdateError.INSTALL_FAILED -> R.string.update_error_install_failed
    },
)
