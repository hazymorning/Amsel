package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.runtime.Composable
import io.github.hazymorning.amsel.app.UpdateState

@Composable
internal fun TestSettings(
    state: SettingsUiState,
    onBack: (() -> Unit)? = {},
    save: SaveSetting = {},
    onSignOut: () -> Unit = {},
    onShareLog: () -> Unit = {},
    onSaveLog: () -> Unit = {},
) = SettingsScreen(
    state,
    onBack,
    open = {},
    save = save,
    onOpenWebUi = {},
    onSignOut = onSignOut,
    followSpeakers = emptyList(),
    update = UpdateState.Unknown,
    onCheckForUpdate = {},
    onInstallUpdate = {},
    downloads = DownloadSettings(),
    onAbsSignIn = { _, _, _ -> null },
    onAbsSignOut = {},
    onShareLog = onShareLog,
    onSaveLog = onSaveLog,
)
