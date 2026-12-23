package io.github.hazymorning.amsel.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.navigation.Tab
import io.github.hazymorning.amsel.ui.theme.LocalReducedMotion
import io.github.hazymorning.amsel.ui.theme.Motion

/** Each tab has its own pages. [searches] counts how often a search was asked for, so each starts anew. */
@Stable
internal class TabStacks(
    current: MutableState<Tab>,
    searchCount: MutableIntState,
    private val openings: SnapshotStateList<Int>,
    private val stacks: List<NavBackStack<NavKey>>,
    closePlayer: () -> Unit,
) {
    private val navigators = stacks.map { Navigator(it, closePlayer) }

    var tab by current
        private set

    var searches by searchCount
        private set

    val atRoot: Boolean get() = stack(tab).size == 1

    val navigator: Navigator get() = navigator(tab)

    fun navigator(of: Tab): Navigator = navigators[of.ordinal]

    fun stack(of: Tab): NavBackStack<NavKey> = stacks[of.ordinal]

    fun openings(of: Tab): Int = openings[of.ordinal]

    /**
     * Leaving a tab, or tapping it again, closes its pages, so none keeps running; the tab opened starts at its top.
     */
    fun open(next: Tab) {
        closePages(tab)
        closePages(next)
        openings[next.ordinal]++
        tab = next
    }

    fun openSearch() {
        closePages(Tab.Search)
        tab = Tab.Search
        searches++
    }

    private fun closePages(of: Tab) {
        val stack = stack(of)
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
}

@Composable
internal fun rememberTabStacks(closePlayer: () -> Unit): TabStacks {
    val current = rememberSaveable { mutableStateOf(Tab.Home) }
    val searches = rememberSaveable { mutableIntStateOf(0) }
    val openings = rememberSaveable(saver = OpeningsSaver) { Tab.entries.map { 0 }.toMutableStateList() }
    val stacks = Tab.entries.map { rememberNavBackStack(it.root) }
    return remember(closePlayer) { TabStacks(current, searches, openings, stacks, closePlayer) }
}

private val OpeningsSaver = listSaver<SnapshotStateList<Int>, Int>({ it.toList() }, { it.toMutableStateList() })

@Composable
internal fun TabPages(tabs: TabStacks, screen: @Composable (Route, Navigator) -> Unit) {
    val pages = Tab.entries.map { tab ->
        rememberDecoratedNavEntries(
            backStack = tabs.stack(tab),
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = { route ->
                NavEntry(route, contentKey = "${tab.name}:$route") {
                    key(tabs.openings(tab)) { screen((route as Route).page, tabs.navigator(tab)) }
                }
            },
        )
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val travel = with(LocalDensity.current) { Motion.AxisTravel.roundToPx() } * if (rtl) -1 else 1
    val still = LocalReducedMotion.current
    NavDisplay(
        entries = pages[tabs.tab.ordinal],
        modifier = Modifier.fillMaxSize(),
        onBack = { tabs.navigator.back() },
        transitionSpec = { betweenPages() },
        popTransitionSpec = { betweenPages() },
        predictivePopTransitionSpec = { edge ->
            if (still) {
                Motion.crossfade()
            } else {
                Motion.predictiveBack(travel, towardRight = edge == NavigationEvent.EDGE_LEFT)
            }
        },
    )
}

/** Tabs change at once; only pages within one fade. */
private fun AnimatedContentTransitionScope<Scene<NavKey>>.betweenPages(): ContentTransform =
    if (initialState.root != targetState.root) Motion.none() else Motion.crossfade()

private val Scene<*>.root: Any get() = (previousEntries.firstOrNull() ?: entries.first()).contentKey
