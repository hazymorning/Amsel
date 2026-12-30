package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.BuildConfig
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MaUser
import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.saving
import io.github.hazymorning.amsel.data.Prefs
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.model.ServerStatus
import io.github.hazymorning.amsel.ui.model.serverStatusOf
import io.github.hazymorning.amsel.ui.screens.setup.hostOf
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    session: StateFlow<SessionState>,
    address: StateFlow<ServerAddress?>,
    user: StateFlow<MaUser?>,
    prefs: StateFlow<Prefs?>,
    private val saveTheme: suspend (String) -> Unit,
    private val signOutAndForget: suspend () -> Unit,
    private val messages: MessageController,
    private val appScope: CoroutineScope,
    private val appVersion: String,
) : ViewModel() {
    private val chosenTheme = MutableStateFlow<ThemeMode?>(null)
    private var signOut: Job? = null

    val state: StateFlow<SettingsUiState> =
        combine(prefs, session, address, user, chosenTheme) { p, s, a, u, theme ->
            settingsState(p, s, a, u, theme, appVersion)
        }.stateIn(
            viewModelScope,
            WhileShown,
            settingsState(prefs.value, session.value, address.value, user.value, null, appVersion),
        )

    fun onThemeChange(mode: ThemeMode) {
        chosenTheme.value = mode
        appScope.launch {
            messages.saving(
                retry = { onThemeChange(mode) },
                undo = { chosenTheme.compareAndSet(mode, null) },
            ) { saveTheme(mode.pref) }
        }
    }

    fun onSignOut() {
        if (signOut?.isActive == true) return
        // Signing out must finish after this screen is gone.
        signOut = appScope.launch {
            try {
                signOutAndForget()
            } catch (e: IOException) {
                messages.show(R.string.settings_sign_out_failed, retry = ::onSignOut)
            }
        }
    }
}

internal fun serverNameOf(session: SessionState): String = when (session) {
    is SessionState.Ready -> session.server.name
    is SessionState.Waiting -> session.serverName
    is SessionState.Offline -> session.serverName
    else -> null
}.orEmpty()

internal fun settingsState(
    prefs: Prefs?,
    session: SessionState,
    address: ServerAddress?,
    user: MaUser?,
    chosenTheme: ThemeMode?,
    appVersion: String,
) = SettingsUiState(
    userName = user?.shownName.orEmpty(),
    serverName = serverNameOf(session),
    serverAddress = address?.let(::hostOf).orEmpty(),
    appVersion = appVersion,
    prefs = (prefs ?: Prefs()).let { if (chosenTheme == null) it else it.copy(theme = chosenTheme.pref) },
    connection = serverStatusOf(session),
)

@Immutable
data class SettingsUiState(
    val userName: String,
    val serverName: String,
    val serverAddress: String,
    val appVersion: String,
    val prefs: Prefs = Prefs(),
    val connection: ServerStatus = ServerStatus.Connected,
) {
    val theme: ThemeMode get() = ThemeMode.of(prefs.theme)
}

@Composable
internal fun rememberSettingsViewModel(): SettingsViewModel {
    val graph = LocalContext.current.graph
    return viewModel {
        val data = graph.data
        SettingsViewModel(
            session = data.session.state,
            address = data.session.address,
            user = data.session.user,
            prefs = data.prefs.prefs,
            saveTheme = data.prefs::setTheme,
            signOutAndForget = {
                data.session.signOut()
                graph.report.clear()
            },
            messages = graph.messages,
            appScope = graph.scope,
            appVersion = BuildConfig.VERSION_NAME,
        )
    }
}
