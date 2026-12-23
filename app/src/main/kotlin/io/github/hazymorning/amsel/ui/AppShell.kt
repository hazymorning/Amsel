package io.github.hazymorning.amsel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import io.github.hazymorning.amsel.app.Offer
import io.github.hazymorning.amsel.ui.components.Dock
import io.github.hazymorning.amsel.ui.components.DockActions
import io.github.hazymorning.amsel.ui.components.EdgeShadow
import io.github.hazymorning.amsel.ui.components.LocalDockInset
import io.github.hazymorning.amsel.ui.components.MessageHost
import io.github.hazymorning.amsel.ui.components.NavBarItem
import io.github.hazymorning.amsel.ui.components.NavBarSpeaker
import io.github.hazymorning.amsel.ui.components.NavRail
import io.github.hazymorning.amsel.ui.components.OfferHost
import io.github.hazymorning.amsel.ui.components.PreloadCover
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.navigation.BarItem
import io.github.hazymorning.amsel.ui.navigation.DeepLink
import io.github.hazymorning.amsel.ui.navigation.DockControl
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.navigation.Tab
import io.github.hazymorning.amsel.ui.theme.LocalPageWidth
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.hasRail
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Immutable
data class ShellUiState(
    val nowPlaying: NowPlayingUi?,
    val speaker: SpeakerUi,
    val bar: List<BarItem>,
    val dock: List<DockControl> = DockControl.Default.visible,
    val offer: Offer? = null,
    val opening: DeepLink? = null,
)

interface ShellActions {
    fun playOn()

    fun group()

    fun volume()

    fun sleepTimer()

    fun toggleFavorite()

    fun control(control: PlayerControl)

    fun take(offer: Offer)

    fun dismiss(offer: Offer)

    fun opened()
}

class ShellSlots(
    val screen: @Composable (route: Route, navigator: Navigator) -> Unit,
    val nowPlaying: @Composable (onClose: () -> Unit, navigator: Navigator) -> Unit,
    val sheets: @Composable (navigator: Navigator) -> Unit,
)

@Composable
fun AppShell(
    state: ShellUiState,
    actions: ShellActions,
    slots: ShellSlots,
    messages: SnackbarHostState,
    layer: PlayerLayerState = rememberPlayerLayerState(),
) {
    val scope = rememberCoroutineScope()
    val openPlayer: () -> Unit = { scope.launch { layer.open() } }
    val closePlayer: () -> Unit = { scope.launch { layer.close() } }
    val tabs = rememberTabStacks(closePlayer)
    val upNextAsked = remember { mutableStateOf(false) }
    OpenDeepLink(state, actions, tabs, layer, upNextAsked)
    val nowPlaying = state.nowPlaying
    LaunchedEffect(nowPlaying == null) { if (nowPlaying == null) layer.close() }
    // A tab removed from the bar keeps its open pages; back at its root, which nothing reaches any more, the user is
    // taken Home. Search is exempt: Home's field opens it.
    val stranded = tabs.tab != Tab.Search && state.bar.none { it.tab == tabs.tab }
    LaunchedEffect(stranded, tabs.atRoot) { if (stranded && tabs.atRoot) tabs.open(Tab.Home) }

    val dockActions = remember(actions, tabs, openPlayer) {
        DockActions(
            open = openPlayer,
            arrange = { tabs.navigator.open(Route.Dock) },
            playOn = actions::playOn,
            volume = actions::volume,
            sleepTimer = actions::sleepTimer,
            toggleFavorite = actions::toggleFavorite,
            control = actions::control,
        )
    }
    val rail = hasRail()
    val railEdge = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Start)
    val dockHeight = remember { mutableIntStateOf(0) }
    CompositionLocalProvider(
        LocalOpenNowPlaying provides openPlayer,
        LocalNewSearch provides tabs.searches,
        LocalStartSearch provides tabs::openSearch,
        LocalUpNextAsked provides upNextAsked,
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Row(Modifier.fillMaxSize()) {
                if (rail) NavRail { Places(state, actions, tabs, rail = true) }
                val besideRail = if (rail) Modifier.consumeWindowInsets(railEdge) else Modifier
                Box(Modifier.weight(1f).fillMaxHeight().then(besideRail)) {
                    val density = LocalDensity.current
                    val dockInset = remember(density) {
                        derivedStateOf { with(density) { dockHeight.intValue.toDp() } }
                    }
                    val window = LocalWindowInfo.current.containerDpSize.width
                    CompositionLocalProvider(
                        LocalDockInset provides dockInset,
                        LocalPageWidth provides if (rail) window - Sizes.Rail else window,
                    ) { TabPages(tabs, slots.screen) }
                    EdgeShadow(Modifier.align(Alignment.BottomCenter).offset { IntOffset(0, -dockHeight.intValue) })
                    Dock(
                        nowPlaying,
                        state.speaker,
                        state.dock,
                        dockActions,
                        covered = layer.isOpen,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { dockHeight.intValue = it.height }
                            .then(if (nowPlaying != null) Modifier.layerDrag(layer) else Modifier),
                        tabs = if (rail) null else ({ Places(state, actions, tabs, Modifier.weight(1f)) }),
                    )
                }
            }
            BackHandler(enabled = !layer.isOpen && tabs.atRoot && tabs.tab != Tab.Home) { tabs.open(Tab.Home) }
            if (nowPlaying != null) {
                PlayerLayer(layer, onClose = closePlayer) {
                    Surface(Modifier.fillMaxSize().layerDrag(layer), color = MaterialTheme.colorScheme.surface) {
                        slots.nowPlaying(closePlayer, tabs.navigator)
                    }
                }
                PreloadCover(nowPlaying.art)
            }
            slots.sheets(tabs.navigator)
            val clearOfRail = if (rail) Modifier.windowInsetsPadding(railEdge).padding(start = Sizes.Rail) else Modifier
            val safeDrawing = WindowInsets.safeDrawing
            val keyboard = WindowInsets.ime
            FloatingBars(state, actions, messages, clearOfRail) {
                val overDock = maxOf(dockHeight.intValue, keyboard.getBottom(this)) + Space.Sibling.roundToPx()
                val overFooter = safeDrawing.getBottom(this) + OverFooter.roundToPx()
                (overDock + (overFooter - overDock) * layer.fraction).roundToInt()
            }
        }
    }
}

@Composable
private fun Places(
    state: ShellUiState,
    actions: ShellActions,
    tabs: TabStacks,
    modifier: Modifier = Modifier,
    rail: Boolean = false,
) {
    val arrange = { tabs.navigator.open(Route.Bar) }
    for (item in state.bar) {
        val tab = item.tab
        if (tab == null) {
            val playing = state.nowPlaying?.isPlaying == true
            NavBarSpeaker(state.speaker, playing, actions::playOn, arrange, rail, modifier)
        } else {
            val icon = if (tab == tabs.tab) tab.selectedIcon else tab.icon
            NavBarItem(stringResource(tab.label), icon, tab == tabs.tab, { tabs.open(tab) }, arrange, modifier, rail)
        }
    }
}

/** A message stands over an offer, and both over what is at the foot of the screen. */
@Composable
private fun BoxScope.FloatingBars(
    state: ShellUiState,
    actions: ShellActions,
    messages: SnackbarHostState,
    modifier: Modifier,
    foot: Density.() -> Int,
) {
    val offerHeight = remember { mutableIntStateOf(0) }
    OfferHost(
        state.offer,
        state.speaker,
        onTake = actions::take,
        onDismiss = actions::dismiss,
        onSpeaker = actions::playOn,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .then(modifier)
            .offset { IntOffset(0, -foot()) }
            .onSizeChanged { offerHeight.intValue = it.height },
    )
    MessageHost(
        messages,
        Modifier.align(Alignment.BottomCenter).then(modifier).offset {
            val offer = offerHeight.intValue
            IntOffset(0, -(foot() + if (offer > 0) offer + Space.S2.roundToPx() else 0))
        },
    )
}

private val OverFooter = Space.S1

val LocalOpenNowPlaying = staticCompositionLocalOf<() -> Unit> { {} }

val LocalNewSearch = compositionLocalOf { 0 }

val LocalStartSearch = staticCompositionLocalOf<() -> Unit> { {} }
