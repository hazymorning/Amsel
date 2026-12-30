package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performSemanticsAction
import io.github.hazymorning.amsel.sample.PlayerSample
import io.github.hazymorning.amsel.testing.ScreenshotTest
import io.github.hazymorning.amsel.testing.ShotVariant
import io.github.hazymorning.amsel.ui.AppShell
import io.github.hazymorning.amsel.ui.NoShellActions
import io.github.hazymorning.amsel.ui.PlayerLayerState
import io.github.hazymorning.amsel.ui.ShellSlots
import io.github.hazymorning.amsel.ui.ShellUiState
import io.github.hazymorning.amsel.ui.navigation.BarItem
import io.github.hazymorning.amsel.ui.screens.downloads.AbsSignInAction
import io.github.hazymorning.amsel.ui.theme.AmselSheet
import org.junit.Test

class SettingsShots : ScreenshotTest() {
    @Test fun settings() = snap("settings", listOf(ShotVariant.LargeFont)) { Settings() }

    @Test fun settingsPlace() = snap("settings_place") {
        Settings(place = true)
    }

    @Test fun foot() = snap(
        "settings_foot",
        listOf(ShotVariant.Light, ShotVariant.Dark),
        before = { onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, END) } },
    ) {
        Shell(BarItem.Default) { Settings() }
    }

    @Test fun bar() = snap("settings_bar") {
        val places = BarItem.arrangement(null)
            .with(BarItem.Search, on = false)
            .with(BarItem.Settings, on = false)
            .with(BarItem.Albums, on = true)
            .with(BarItem.Podcasts, on = true)
        Shell(places.visible) { BarScreen(places, onChange = {}, onBack = {}) }
    }

    @Test fun downloadsSignIn() = snapScreen("downloads_sign_in", listOf(ShotVariant.Light, ShotVariant.Dark)) {
        Settings()
        AmselSheet(onDismiss = {}) {
            val onSignIn: AbsSignInAction = { _, _, _ -> null }
            DownloadsSheetContent(DownloadSettings(), onWifiOnlyChange = {}, onSignIn = onSignIn, onSignOut = {})
        }
    }

    @Test fun report() = snapScreen("report", listOf(ShotVariant.Light, ShotVariant.Dark)) {
        Settings()
        AmselSheet(onDismiss = {}) { ReportSheetContent(onShare = {}, onSave = {}) }
    }
}

@Composable
private fun Shell(bar: List<BarItem>, screen: @Composable () -> Unit) = AppShell(
    ShellUiState(PlayerSample.nowPlaying, PlayerSample.nowPlaying.speaker, bar),
    remember { NoShellActions() },
    ShellSlots(screen = { _, _ -> screen() }, nowPlaying = { _, _ -> }, sheets = {}),
    messages = remember { SnackbarHostState() },
    layer = remember { PlayerLayerState(open = false) },
)

@Composable
private fun Settings(place: Boolean = false) = TestSettings(
    SettingsUiState(
        userName = "Anna",
        serverName = "Home",
        serverAddress = "192.168.1.20",
        appVersion = "0.1.0",
    ),
    onBack = if (place) null else ({}),
)

private const val END = 100_000f
