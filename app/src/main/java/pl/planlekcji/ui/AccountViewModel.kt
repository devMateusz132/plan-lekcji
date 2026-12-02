package pl.planlekcji.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.librus.LibrusErrorKind
import pl.planlekcji.librus.LibrusException
import pl.planlekcji.librus.LibrusSession
import pl.planlekcji.librus.LibrusSync
import pl.planlekcji.librus.PortalTokens
import pl.planlekcji.librus.SynergiaAccount
import pl.planlekcji.librus.SyncStatus

sealed interface LoginState {
    data object Idle : LoginState
    data object Working : LoginState
    data class ChooseAccount(val tokens: PortalTokens, val accounts: List<SynergiaAccount>) : LoginState
    data class Failed(val error: LibrusErrorKind) : LoginState
}

class AccountViewModel(
    private val librus: LibrusSync,
    val session: StateFlow<LibrusSession?>,
    val syncStatus: StateFlow<SyncStatus>,
    val loginRemembered: StateFlow<Boolean>,
) : ViewModel() {

    private val loginState = MutableStateFlow<LoginState>(LoginState.Idle)
    val login: StateFlow<LoginState> = loginState.asStateFlow()

    fun logIn(identifier: String, password: String, remember: Boolean) = runLogin {
        when (val result = librus.login(identifier, password, remember)) {
            LibrusSync.LoginResult.Done -> LoginState.Idle
            is LibrusSync.LoginResult.ChooseAccount -> LoginState.ChooseAccount(result.tokens, result.accounts)
        }
    }

    fun chooseAccount(tokens: PortalTokens, account: SynergiaAccount) = runLogin {
        librus.finishLogin(tokens, account)
        LoginState.Idle
    }

    fun forgetLogin() = librus.forgetLogin()

    fun syncNow() {
        viewModelScope.launch { librus.sync() }
    }

    fun logOut() {
        viewModelScope.launch {
            librus.logout()
            loginState.value = LoginState.Idle
        }
    }

    private fun runLogin(block: suspend () -> LoginState) {
        if (loginState.value == LoginState.Working) return
        loginState.value = LoginState.Working
        viewModelScope.launch {
            loginState.value = try {
                block()
            } catch (e: LibrusException) {
                LoginState.Failed(e.kind)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                LoginState.Failed(LibrusErrorKind.UNEXPECTED)
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as PlanLekcjiApp
                AccountViewModel(app.librusSync, app.sessionStore.session, app.syncStatus.status, app.credentialStore.saved)
            }
        }
    }
}
