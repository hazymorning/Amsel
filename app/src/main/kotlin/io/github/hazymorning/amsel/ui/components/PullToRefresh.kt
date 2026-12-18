package io.github.hazymorning.amsel.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * [content] must scroll vertically (a lazy list or verticalScroll), or the pull never starts. It follows the
 * pull down, and the disc stands in the room it leaves, midway between the status bar and the content's first
 * line, [firstLine] under the status bar. The room is the top of [scroll]: away from it there is none, and while
 * it refreshes the content scrolls it shut before scrolling itself, the disc going with it under the status bar,
 * still spinning: only a finished refresh shrinks it away. As [ScrollEdges] does, it shows the status strip while
 * [scroll] or the room has gone under it. Each of its items takes the modifier it is given: TalkBack cannot pull,
 * so every item offers Refresh as an action. Not [enabled], as while Home is edited, there is neither pull nor
 * action.
 */
@Composable
fun AmselPullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    firstLine: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    scroll: ScrollableState? = null,
    content: @Composable BoxScope.(itemActions: Modifier) -> Unit,
) {
    val state = rememberPullToRefreshState()
    val refresh by rememberUpdatedState(onRefresh)
    val refreshLabel = stringResource(R.string.refresh)
    val itemActions = remember(refreshLabel) {
        val actions = listOf(
            CustomAccessibilityAction(refreshLabel) {
                refresh()
                true
            },
        )
        Modifier.semantics { customActions = actions }
    }
    // How far the content stands down while it refreshes: the disc and the room under it.
    val reach = Disc + firstLine
    // Not enabled, a refresh still running shows nothing, and shows again once enabled if it still runs.
    val busy = refreshing && enabled
    val reachPx = with(LocalDensity.current) { reach.toPx() }
    val scope = rememberCoroutineScope()
    val latestScroll by rememberUpdatedState(scroll)
    val room = remember(state, reachPx) {
        RefreshRoom(state, reachPx, scope, busy, away = { latestScroll?.canScrollBackward == true })
    }
    LaunchedEffect(room, busy) { room.follow(busy) }
    if (scroll != null) ScrollEdges(scroll) { scroll.canScrollBackward || room.under }
    Box(modifier.pullToRefresh(busy, state, enabled, threshold = reach, onRefresh = onRefresh)) {
        Box(Modifier.fillMaxSize().nestedScroll(room).graphicsLayer { translationY = room.height }) {
            content(if (enabled) itemActions else Modifier)
        }
        // The disc slides under the status bar as the room scrolls away with the page.
        Box(
            Modifier
                .matchParentSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .clipToBounds(),
        ) {
            RefreshDisc(room, state, busy, firstLine, Modifier.align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun RefreshDisc(
    room: RefreshRoom,
    state: PullToRefreshState,
    busy: Boolean,
    firstLine: Dp,
    modifier: Modifier,
) {
    val busyLabel = stringResource(R.string.refreshing)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .offset {
                // Midway in the room the pull holds, and as much higher as the content's scroll has taken of it.
                val y = (firstLine.toPx() + room.held - Disc.toPx()) / 2f - room.taken
                IntOffset(0, y.roundToInt())
            }
            .size(Disc)
            .clearAndSetSemantics {
                if (busy) {
                    contentDescription = busyLabel
                    liveRegion = LiveRegionMode.Polite
                }
            }
            .layout { measurable, _ ->
                // Grown in size, not scaled: scaling would thin the ring's line with it.
                val side = (Disc.toPx() * (room.held / room.reach).coerceIn(0f, 1f)).roundToInt()
                val disc = measurable.measure(Constraints.fixed(side, side))
                layout(Disc.roundToPx(), Disc.roundToPx()) {
                    disc.place((Disc.roundToPx() - side) / 2, (Disc.roundToPx() - side) / 2)
                }
            }
            .background(colors.surfaceContainerLow, Shapes.Circle),
        contentAlignment = Alignment.Center,
    ) {
        val ring = Modifier.fillMaxSize(Sizes.Icon / Disc)
        Crossfade(room.spinning, animationSpec = Motion.effects(), label = "refresh") { spinning ->
            if (spinning) {
                Spinner(ring, color = colors.onSurfaceVariant)
            } else {
                Spinner(ring, color = colors.onSurfaceVariant, progress = { state.distanceFraction })
            }
        }
    }
}

/**
 * How far the content stands down, in pixels: as far as the pull or the refresh holds it, less what the content's
 * own scroll has taken while it refreshed.
 */
@Stable
private class RefreshRoom(
    private val pull: PullToRefreshState,
    val reach: Float,
    private val scope: CoroutineScope,
    busy: Boolean,
    /** Whether the content has scrolled from its top, by any means: a jump such as the letter scrubber's too. */
    private val away: () -> Boolean,
) : NestedScrollConnection {
    private var refreshing = busy
    private var shut by mutableFloatStateOf(0f)
    private var settling: Job? = null

    /** From a refresh's start until its disc has shrunk away, so its end does not show the pull's ring. */
    var spinning by mutableStateOf(busy)
        private set

    /** As far as the pull or the refresh holds the content down, whatever its own scroll has taken. */
    val held: Float get() = pull.distanceFraction * reach

    val height: Float get() = if (away()) 0f else (held - shut).coerceAtLeast(0f)

    /** How much of the room the content's scroll has taken: all of it once the content has left its top. */
    val taken: Float get() = if (away()) reach else shut

    /** Whether some of the room has gone under the status bar. */
    val under: Boolean get() = height < held

    suspend fun follow(busy: Boolean) {
        refreshing = busy
        settling?.cancel()
        if (busy) {
            shut = 0f
            spinning = true
        } else {
            snapshotFlow { pull.distanceFraction }.first { it == 0f }
            spinning = false
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Scrolled back to the top, the content finds the room shut rather than standing down at once.
        if (away()) {
            shut = reach
            return Offset.Zero
        }
        // Outside a refresh the pull state takes the room back itself; scroll taken here would be lost to the list.
        if (available.y >= 0f || !refreshing) return Offset.Zero
        settling?.cancel()
        val taken = minOf(-available.y, height)
        shut += taken
        return Offset(0f, -taken)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f) return Offset.Zero
        if (!refreshing) {
            // A new pull opens the whole room.
            if (held == 0f) shut = 0f
            return Offset.Zero
        }
        settling?.cancel()
        val hidden = minOf(shut, held)
        val given = minOf(available.y, hidden)
        shut = hidden - given
        return Offset(0f, given)
    }

    // A room left part open settles open or shut, whichever is nearer.
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val shown = height
        if (refreshing && shown > 0f && shown < held) {
            val to = if (shown < held / 2f) held else 0f
            settling = scope.launch {
                animate(shut, to, animationSpec = Motion.spatialSlow()) { value, _ -> shut = value }
            }
        }
        return Velocity.Zero
    }
}

private val Disc = 40.dp
