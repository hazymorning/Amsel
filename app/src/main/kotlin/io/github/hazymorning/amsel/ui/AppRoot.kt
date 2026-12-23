package io.github.hazymorning.amsel.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.Message
import io.github.hazymorning.amsel.app.MessageAction
import io.github.hazymorning.amsel.app.Offer
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.components.FailedState
import io.github.hazymorning.amsel.ui.components.LocalDownloadMarks
import io.github.hazymorning.amsel.ui.components.LocalMusicPlays
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.navigation.BarItem
import io.github.hazymorning.amsel.ui.navigation.DeepLink
import io.github.hazymorning.amsel.ui.navigation.DockControl
import io.github.hazymorning.amsel.ui.screens.player.NowPlayingRoute
import io.github.hazymorning.amsel.ui.screens.setup.SetupRoute
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import io.github.hazymorning.amsel.ui.theme.applyNightMode
import io.github.hazymorning.amsel.ui.theme.isNight

@Composable
fun AppRoot(graph: AppGraph, opening: DeepLink?, onOpened: () -> Unit) {
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    val stored = prefs?.theme
    val context = LocalContext.current
    LaunchedEffect(stored) { if (stored != null) context.applyNightMode(ThemeMode.of(stored)) }
    AmselTheme(ThemeMode.of(stored)) {
        SystemBarsFollowTheme()
        val session by graph.data.session.state.collectAsStateWithLifecycle()
        val signedOut = session == SessionState.NeedsSetup || session == SessionState.Unsupported
        LaunchedEffect(signedOut, opening) { if (signedOut && opening != null) onOpened() }
        when (session) {
            SessionState.Restoring -> Unit

            SessionState.NeedsSetup -> SetupRoute()

            SessionState.Unsupported -> FailedState(
                PlaybackR.string.error_too_old,
                onRetry = graph.data.session::reconnect,
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            )

            else -> Main(graph, opening, onOpened)
        }
    }
}

@Composable
private fun SystemBarsFollowTheme() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val light = !MaterialTheme.colorScheme.isNight
    LaunchedEffect(window, view, light) {
        val bars = WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = light
        bars.isAppearanceLightNavigationBars = light
    }
}

@Composable
private fun Main(graph: AppGraph, opening: DeepLink?, onOpened: () -> Unit) {
    val context = LocalContext.current
    val sheet = retain { mutableStateOf<AppSheet?>(null) }
    val messages = remember { SnackbarHostState() }
    val askNotifications = rememberNotificationAsk()
    val actions = remember(graph, context, askNotifications) { AppActions(context, graph, sheet, askNotifications) }
    ShowMessages(graph.messages, messages)
    OfflineNotice(graph)
    OfferDownloads(graph, actions)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { graph.downloading.resume() }
    LaunchedEffect(opening) {
        if (opening == DeepLink.Search || opening == DeepLink.NowPlaying || opening == DeepLink.UpNext) {
            sheet.value = null
        }
    }

    val nowPlaying by graph.playing.nowPlaying.collectAsStateWithLifecycle()
    val speaker by graph.playing.speaker.collectAsStateWithLifecycle()
    val offer by graph.offers.shown.collectAsStateWithLifecycle()
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    val bar = remember(prefs?.barPlaces) { BarItem.of(prefs?.barPlaces) }
    val dock = remember(prefs?.dockControls) { DockControl.arrangement(prefs?.dockControls).visible }
    CompositionLocalProvider(
        LocalAppActions provides actions,
        LocalDownloadMarks provides graph.downloading.marks.collectAsStateWithLifecycle(),
        LocalMusicPlays provides remember { derivedStateOf { nowPlaying?.isPlaying == true } },
    ) {
        AppShell(
            ShellUiState(nowPlaying, speaker, bar, dock, offer, opening),
            remember(graph, actions, onOpened) { RootActions(graph, actions, onOpened) },
            remember(sheet) {
                ShellSlots(
                    screen = { route, navigator -> RouteContent(route, navigator) },
                    nowPlaying = { onClose, navigator -> NowPlayingRoute(onClose, navigator) },
                    sheets = { navigator -> AppSheets(sheet, navigator) },
                )
            },
            messages,
        )
    }
}

private class RootActions(
    private val graph: AppGraph,
    private val actions: AppActions,
    private val onOpened: () -> Unit,
) : ShellActions {
    override fun playOn() = actions.open(AppSheet.PlayOn)

    override fun group() = actions.open(AppSheet.Group)

    override fun volume() = actions.open(AppSheet.Volume)

    override fun sleepTimer() = actions.open(AppSheet.SleepTimer)

    override fun toggleFavorite() = graph.playing.toggleHeart()

    override fun control(control: PlayerControl) = graph.playback.control(control)

    override fun take(offer: Offer) = graph.offers.take(offer)

    override fun dismiss(offer: Offer) = graph.offers.dismiss(offer)

    override fun opened() = onOpened()
}

@Composable
private fun OfferDownloads(graph: AppGraph, actions: AppActions) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(graph, actions, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            graph.downloadOffer.offers.collect { item ->
                val download = MessageAction(R.string.download) { actions.download(item) }
                graph.messages.post(Message(R.string.download_offer, item.title, download))
            }
        }
    }
}
