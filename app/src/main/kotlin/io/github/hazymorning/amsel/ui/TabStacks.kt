package io.github.hazymorning.amsel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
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

/**
 * Each tab decorates its own entries, so a page keeps its scroll position under the pages opened above
 * it. Content keys carry the tab, so the same album open in two tabs is two pages, as is one opened again
 * above itself ([Route.Again]).
 */
@Stable
internal class TabStacks(
    private val stacks: Map<Tab, NavBackStack<NavKey>>,
    private val navigators: Map<Tab, Navigator>,
    private val decorated: Map<Tab, List<NavEntry<NavKey>>>,
    private val openings: SnapshotStateList<Int>,
) {
    fun stack(tab: Tab): NavBackStack<NavKey> = stacks.getValue(tab)

    fun entries(tab: Tab): List<NavEntry<NavKey>> = decorated.getValue(tab)

    fun navigator(tab: Tab): Navigator = navigators.getValue(tab)

    fun popToRoot(tab: Tab) {
        val stack = stack(tab)
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** Opens [tab] afresh: its pages closed, its root at the top. */
    fun reset(tab: Tab) {
        popToRoot(tab)
        openings[tab.ordinal]++
    }
}

@Composable
internal fun rememberTabStacks(closePlayer: () -> Unit, slots: ShellSlots): TabStacks {
    val stacks = Tab.entries.associateWith { rememberNavBackStack(it.root) }
    val navigators = Tab.entries.associateWith { t -> remember(t) { Navigator(stacks.getValue(t), closePlayer) } }
    val openings = rememberSaveable(saver = OpeningsSaver) { Tab.entries.map { 0 }.toMutableStateList() }
    val decorated = Tab.entries.associateWith { t ->
        val navigator = navigators.getValue(t)
        rememberDecoratedNavEntries(
            backStack = stacks.getValue(t),
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = { route ->
                // A new opening keys the page anew, so its saved scroll positions start over.
                NavEntry(route, contentKey = "${t.name}:$route") {
                    key(openings[t.ordinal]) { slots.screen((route as Route).page, navigator) }
                }
            },
        )
    }
    return TabStacks(stacks, navigators, decorated, openings)
}

private val OpeningsSaver = listSaver<SnapshotStateList<Int>, Int>({ it.toList() }, { it.toMutableStateList() })

/** Identifies the scene's tab: the content key of its stack's first entry. */
internal fun Scene<*>.root(): Any = (previousEntries.firstOrNull() ?: entries.first()).contentKey

@Composable
internal fun TabPages(tabs: TabStacks, tab: Tab, modifier: Modifier = Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val travel = with(LocalDensity.current) { Motion.AxisTravel.roundToPx() } * if (rtl) -1 else 1
    val still = LocalReducedMotion.current
    NavDisplay(
        entries = tabs.entries(tab),
        modifier = modifier,
        onBack = { tabs.navigator(tab).back() },
        transitionSpec = {
            when {
                initialState.root() != targetState.root() -> Motion.none()
                else -> Motion.crossfade()
            }
        },
        // NavDisplay can take switching tabs from a page for a pop; it is still a tab change.
        popTransitionSpec = {
            when {
                initialState.root() != targetState.root() -> Motion.none()
                else -> Motion.crossfade()
            }
        },
        predictivePopTransitionSpec = { edge ->
            if (still) {
                Motion.crossfade()
            } else {
                Motion.predictiveBack(travel, towardRight = edge == NavigationEvent.EDGE_LEFT)
            }
        },
    )
}
