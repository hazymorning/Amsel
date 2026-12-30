package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.UpdateState
import io.github.hazymorning.amsel.data.PrefsStore
import io.github.hazymorning.amsel.data.lastAbsAccount
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.ChoiceSheet
import io.github.hazymorning.amsel.ui.components.MaterialScreen
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.ScrollEdges
import io.github.hazymorning.amsel.ui.components.SheetQuestion
import io.github.hazymorning.amsel.ui.components.TabHeader
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.screens.downloads.AbsSignInAction
import io.github.hazymorning.amsel.ui.theme.AmselSheet
import io.github.hazymorning.amsel.ui.theme.Space

typealias SaveSetting = (suspend PrefsStore.() -> Unit) -> Unit

/** Without [onBack] it is a place of the bar: a large title that scrolls away, no back arrow. */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: (() -> Unit)?,
    open: (Route) -> Unit,
    save: SaveSetting,
    onOpenWebUi: () -> Unit,
    onSignOut: () -> Unit,
    followSpeakers: List<FollowSpeaker>,
    update: UpdateState,
    onCheckForUpdate: () -> Unit,
    onInstallUpdate: (UpdateState.Available) -> Unit,
    downloads: DownloadSettings,
    onAbsSignIn: AbsSignInAction,
    onAbsSignOut: () -> Unit,
    onShareLog: () -> Unit,
    onSaveLog: () -> Unit,
) {
    val title = stringResource(R.string.settings)
    val prefs = state.prefs
    val scroll = rememberScrollState()
    var choosing by rememberSaveable { mutableStateOf<SettingsSheet?>(null) }
    val place = onBack == null
    val titleHeight = remember { mutableIntStateOf(0) }
    val scrolled by remember { derivedStateOf { titleHeight.intValue > 0 && scroll.value >= titleHeight.intValue } }
    MaterialScreen(
        narrow = true,
        bar = { PageTopBar(title, onBack, showTitle = !place || scrolled) },
        barShown = if (place) scrolled else null,
    ) { insets ->
        ScrollEdges(scroll)
        PageWithBird(Modifier.fillMaxSize().verticalScroll(scroll).padding(insets)) {
            if (place) TabHeader(title, Modifier.onSizeChanged { titleHeight.intValue = it.height }, below = 0.dp)
            val signedIn = if (state.userName.isBlank()) {
                stringResource(R.string.settings_signed_in)
            } else {
                stringResource(R.string.settings_signed_in_as, state.userName)
            }
            val signOut = stringResource(R.string.settings_sign_out)
            val signOutBeside = buttonFitsBeside(signedIn, signOut)
            val where = listOf(state.serverName, state.serverAddress, connectionLine(state.connection))
            SettingsGroup(
                stringResource(R.string.settings_account),
                above = if (place) TitleToGroup else Space.Sibling,
            ) {
                accountRows(signedIn, where, signOut, signOutBeside) { choosing = SettingsSheet.SignOut }
                row { shape ->
                    SettingRow(
                        stringResource(R.string.open_music_assistant),
                        shape,
                        subtitle = stringResource(R.string.settings_web_ui_detail),
                        onClick = onOpenWebUi,
                        glyph = R.drawable.ic_browser,
                        trailing = { ExternalGlyph() },
                    )
                }
            }
            SettingsGroup(stringResource(R.string.settings_playback), above = BetweenGroups) {
                row { shape ->
                    ToggleRow(
                        stringResource(R.string.settings_ask_before_playing),
                        prefs.askBeforePlaying,
                        shape,
                        detail = stringResource(R.string.settings_ask_before_playing_detail),
                        glyph = R.drawable.ic_tap,
                    ) { save { setAskBeforePlaying(it) } }
                }
                row { shape ->
                    SettingRow(
                        stringResource(R.string.settings_follow),
                        shape,
                        subtitle = followLine(prefs.followPlaying, followSpeakers, prefs.followSkipped),
                        onClick = { open(Route.Follow) },
                        glyph = R.drawable.ic_speaker,
                    )
                }
                row { shape ->
                    FromAwayRow(prefs.speakersFromAway, shape) { save { setSpeakersFromAway(it) } }
                }
                row { shape ->
                    ValueRow(
                        stringResource(R.string.settings_volume_limit),
                        limitLabel(prefs.volumeLimit),
                        shape,
                        R.drawable.ic_volume,
                    ) { choosing = SettingsSheet.VolumeLimit }
                }
                row { shape ->
                    SettingRow(
                        stringResource(R.string.sleep_timer),
                        shape,
                        subtitle = sleepLine(prefs),
                        onClick = { open(Route.SleepTimer) },
                        glyph = R.drawable.ic_sleep,
                    )
                }
                row { shape ->
                    SettingRow(
                        stringResource(R.string.hints),
                        shape,
                        subtitle = hintsLine(prefs),
                        onClick = { open(Route.Hints) },
                        glyph = R.drawable.ic_tip,
                    )
                }
            }
            SettingsGroup(stringResource(R.string.general), above = BetweenGroups) {
                row { shape ->
                    SettingRow(
                        stringResource(R.string.settings_appearance),
                        shape,
                        subtitle = stringResource(R.string.settings_appearance_detail),
                        onClick = { open(Route.Appearance) },
                        glyph = R.drawable.ic_palette,
                    )
                }
                row { shape ->
                    SettingRow(
                        stringResource(R.string.downloads),
                        shape,
                        subtitle = downloadsLine(downloads),
                        onClick = { choosing = SettingsSheet.Downloads },
                        glyph = R.drawable.ic_download,
                    )
                }
                row { shape ->
                    val waiting = update is UpdateState.Available || update is UpdateState.Downloading
                    SettingRow(
                        stringResource(R.string.settings_updates),
                        shape,
                        subtitle = updateLine(update, state.appVersion),
                        onClick = { choosing = SettingsSheet.Updates },
                        glyph = R.drawable.ic_updates,
                        mark = if (waiting) ({ MossDot() }) else null,
                    )
                }
                row { shape ->
                    SettingRow(
                        stringResource(R.string.report),
                        shape,
                        subtitle = stringResource(R.string.report_detail),
                        onClick = { choosing = SettingsSheet.Report },
                        glyph = R.drawable.ic_report,
                    )
                }
                row { shape ->
                    SettingRow(
                        stringResource(R.string.licences),
                        shape,
                        subtitle = stringResource(R.string.licences_detail),
                        onClick = { open(Route.Licences) },
                        glyph = R.drawable.ic_licences,
                    )
                }
            }
            LicenceNote()
        }
    }
    choosing?.let { choice ->
        AmselSheet(onDismiss = { choosing = null }) {
            when (choice) {
                SettingsSheet.Updates -> UpdatesSheetContent(
                    update,
                    state.appVersion,
                    checkAtStart = prefs.lookForUpdates,
                    onCheckAtStartChange = { save { setLookForUpdates(it) } },
                    onCheck = onCheckForUpdate,
                    onInstall = onInstallUpdate,
                )

                SettingsSheet.Downloads -> DownloadsSheetContent(
                    downloads,
                    onWifiOnlyChange = { save { setDownloadOnWifi(it) } },
                    onAbsSignIn,
                    onAbsSignOut,
                )

                SettingsSheet.Report -> ReportSheetContent(
                    onShare = { close(onShareLog) },
                    onSave = { close(onSaveLog) },
                )

                SettingsSheet.SignOut -> SheetQuestion(
                    title = stringResource(R.string.settings_sign_out_title),
                    question = stringResource(R.string.settings_sign_out_question),
                    primary = stringResource(R.string.settings_sign_out),
                    onPrimary = { close(onSignOut) },
                    secondary = stringResource(R.string.player_confirm_cancel),
                    onSecondary = { close() },
                )

                SettingsSheet.VolumeLimit -> ChoiceSheet(
                    stringResource(R.string.settings_volume_limit),
                    LIMITS,
                    prefs.volumeLimit,
                    label = { limitLabel(it) },
                    detail = stringResource(R.string.settings_volume_limit_detail),
                    onPick = {
                        save { setVolumeLimit(it) }
                        close()
                    },
                )
            }
        }
    }
}

internal val BetweenGroups = Space.S8

private val TitleToGroup = Space.S8

private enum class SettingsSheet { VolumeLimit, Updates, Downloads, Report, SignOut }

@Composable
private fun limitLabel(level: Int): String =
    if (level == 0) stringResource(R.string.off) else stringResource(R.string.player_volume_percent, level)

/** 0 is no limit; the others are loud enough for a room and short of startling. */
private val LIMITS = listOf(0, 40, 50, 60, 70, 80)

@Composable
fun SettingsRoute(navigator: Navigator, asPlace: Boolean = false) {
    val context = LocalContext.current
    val graph = context.graph
    val actions = LocalAppActions.current
    val viewModel = rememberSettingsViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val update by graph.updates.state.collectAsStateWithLifecycle()
    val account by graph.data.abs.account.collectAsStateWithLifecycle()
    val used by graph.data.downloads.used.collectAsStateWithLifecycle(null)
    SettingsScreen(
        state = state,
        onBack = if (asPlace) null else navigator::back,
        open = navigator::open,
        save = graph::saveSetting,
        onOpenWebUi = actions::openWebUi,
        onSignOut = viewModel::onSignOut,
        followSpeakers = rememberFollowSpeakers(),
        update = update,
        onCheckForUpdate = graph.updates::checkNow,
        onInstallUpdate = graph.updates::install,
        downloads = DownloadSettings(account, used, state.prefs.downloadOnWifi, state.prefs.lastAbsAccount()),
        onAbsSignIn = graph.downloading::signIn,
        onAbsSignOut = graph.downloading::signOut,
        onShareLog = { graph.report.share(context) },
        onSaveLog = rememberSaveLog(),
    )
}
