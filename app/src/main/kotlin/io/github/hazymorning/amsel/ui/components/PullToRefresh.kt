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
import androidx.compose.ui.semantics.liveRegion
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

@Composable
fun AmselPullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    firstLine: Dp,
    modifier: Modifier,
    enabled: Boolean = true,
    scroll: ScrollableState?,
    content: @Composable BoxScope.(itemActions: List<CustomAccessibilityAction>) -> Unit,
) {
    val state = rememberPullToRefreshState()
    val refresh by rememberUpdatedState(onRefresh)
    val refreshLabel = stringResource(R.string.refresh)
    val itemActions = remember(refreshLabel) { listOf(accessibilityAction(refreshLabel) { refresh() }) }
    val reach = Disc + firstLine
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
            content(if (enabled) itemActions else emptyList())
        }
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

@Stable
private class RefreshRoom(
    private val pull: PullToRefreshState,
    val reach: Float,
    private val scope: CoroutineScope,
    busy: Boolean,
    private val away: () -> Boolean,
) : NestedScrollConnection {
    private var refreshing = busy
    private var shut by mutableFloatStateOf(0f)
    private var settling: Job? = null

    var spinning by mutableStateOf(busy)
        private set

    val held: Float get() = pull.distanceFraction * reach

    val height: Float get() = if (away()) 0f else (held - shut).coerceAtLeast(0f)

    val taken: Float get() = if (away()) reach else shut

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
        if (away()) {
            shut = reach
            return Offset.Zero
        }
        if (available.y >= 0f || !refreshing) return Offset.Zero
        settling?.cancel()
        val taken = minOf(-available.y, height)
        shut += taken
        return Offset(0f, -taken)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f) return Offset.Zero
        if (!refreshing) {
            if (held == 0f) shut = 0f
            return Offset.Zero
        }
        settling?.cancel()
        val hidden = minOf(shut, held)
        val given = minOf(available.y, hidden)
        shut = hidden - given
        return Offset(0f, given)
    }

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
