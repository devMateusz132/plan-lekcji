package pl.planlekcji.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pl.planlekcji.R
import pl.planlekcji.librus.LibrusErrorKind
import pl.planlekcji.librus.LibrusSession
import pl.planlekcji.librus.SyncStatus

/**
 * Konto Librus. Bez [onBack] to ekran startowy: logowanie jest wymagane, więc nie ma
 * dokąd wrócić — zamiast strzałki jest powitanie.
 */
@Composable
fun AccountRoute(onBack: (() -> Unit)?, viewModel: AccountViewModel = viewModel(factory = AccountViewModel.Factory)) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val status by viewModel.syncStatus.collectAsStateWithLifecycle()
    val login by viewModel.login.collectAsStateWithLifecycle()

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .snowScroll()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (onBack != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    Text(stringResource(R.string.account_title), style = MaterialTheme.typography.titleLarge)
                }
            } else {
                Column(modifier = Modifier.padding(top = 32.dp, bottom = 8.dp)) {
                    Icon(
                        Icons.Filled.DateRange,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        stringResource(R.string.app_title),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text(
                        stringResource(R.string.welcome_text),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val current = session
            when {
                current != null -> {
                    val remembered by viewModel.loginRemembered.collectAsStateWithLifecycle()
                    LoggedIn(current, status, remembered, viewModel::syncNow, viewModel::forgetLogin, viewModel::logOut)
                }
                login is LoginState.ChooseAccount -> {
                    val choose = login as LoginState.ChooseAccount
                    ChooseAccount(choose) { viewModel.chooseAccount(choose.tokens, it) }
                }
                else -> LoginForm(
                    working = login == LoginState.Working,
                    error = (login as? LoginState.Failed)?.error ?: status.error.takeIf { it == LibrusErrorKind.SESSION_EXPIRED },
                    onLogin = viewModel::logIn,
                )
            }
        }
    }
}

@Composable
private fun LoginForm(working: Boolean, error: LibrusErrorKind?, onLogin: (String, String, Boolean) -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    // Domyślnie odznaczone — zapisanie hasła w telefonie to świadomy wybór.
    var remember by rememberSaveable { mutableStateOf(false) }
    val canSubmit = !working && email.isNotBlank() && password.isNotEmpty()

    Text(stringResource(R.string.login_intro), style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(
        value = email,
        onValueChange = { email = it },
        label = { Text(stringResource(R.string.login_email)) },
        supportingText = { Text(stringResource(R.string.login_email_hint)) },
        singleLine = true,
        // Bez autokorekty i wielkiej litery — login Synergii to np. „1234567u”.
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
            autoCorrectEnabled = false,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text(stringResource(R.string.login_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (canSubmit) onLogin(email, password, remember) }),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = remember, role = Role.Checkbox, onValueChange = { remember = it }),
    ) {
        Checkbox(checked = remember, onCheckedChange = null)
        Text(stringResource(R.string.remember_login), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
    }
    error?.let {
        Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
    Button(onClick = { onLogin(email, password, remember) }, enabled = canSubmit, modifier = Modifier.fillMaxWidth()) {
        if (working) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(R.string.login_button))
        }
    }
    Text(
        stringResource(if (remember) R.string.login_privacy_remember else R.string.login_privacy),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChooseAccount(state: LoginState.ChooseAccount, onChoose: (pl.planlekcji.librus.SynergiaAccount) -> Unit) {
    Text(stringResource(R.string.choose_account), style = MaterialTheme.typography.titleMedium)
    state.accounts.forEach { account ->
        OutlinedButton(onClick = { onChoose(account) }, modifier = Modifier.fillMaxWidth()) {
            Text(account.studentName ?: account.login)
        }
    }
}

@Composable
private fun LoggedIn(
    session: LibrusSession,
    status: SyncStatus,
    remembered: Boolean,
    onSync: () -> Unit,
    onForget: () -> Unit,
    onLogout: () -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.logged_in_as), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(session.studentName ?: session.accountLogin, style = MaterialTheme.typography.titleLarge)
            Text(syncStatusText(status), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(if (remembered) R.string.login_remembered else R.string.login_not_remembered),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            status.error?.let {
                Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    Button(onClick = onSync, enabled = !status.running, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (status.running) R.string.syncing else R.string.sync_now))
    }
    if (remembered) {
        OutlinedButton(onClick = onForget, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.forget_login))
        }
    }
    TextButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.logout))
    }
}

@Composable
fun errorMessage(kind: LibrusErrorKind): String = stringResource(
    when (kind) {
        LibrusErrorKind.WRONG_CREDENTIALS -> R.string.error_wrong_credentials
        LibrusErrorKind.CAPTCHA -> R.string.error_captcha
        LibrusErrorKind.MAINTENANCE -> R.string.error_maintenance
        LibrusErrorKind.SESSION_EXPIRED -> R.string.error_session_expired
        LibrusErrorKind.ACCOUNT_DISCONNECTED -> R.string.error_account_disconnected
        LibrusErrorKind.NO_STUDENT_ACCOUNTS -> R.string.error_no_accounts
        LibrusErrorKind.ACTION_REQUIRED -> R.string.error_action_required
        LibrusErrorKind.TIMETABLE_NOT_PUBLIC -> R.string.error_timetable_not_public
        LibrusErrorKind.NETWORK -> R.string.error_network
        LibrusErrorKind.UNEXPECTED -> R.string.error_unexpected
    },
)

/** Krótko do chipa w nagłówku: „Librus 7:12”. */
@Composable
fun syncStatusChipText(status: SyncStatus): String =
    status.lastSuccessAtMillis?.let { stringResource(R.string.chip_synced, formatSyncTime(it)) }
        ?: stringResource(R.string.never_synced)

@Composable
fun syncStatusText(status: SyncStatus): String = when {
    status.running -> stringResource(R.string.syncing)
    status.lastSuccessAtMillis != null -> stringResource(R.string.synced_at, formatSyncTime(status.lastSuccessAtMillis))
    else -> stringResource(R.string.never_synced)
}

fun formatSyncTime(millis: Long): String {
    val time = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
    val today = java.time.LocalDate.now()
    val clock = pl.planlekcji.domain.TimeFormat.time(time.toLocalTime())
    return if (time.toLocalDate() == today) clock else "${pl.planlekcji.domain.TimeFormat.dayAndMonth(time.toLocalDate())}, $clock"
}
