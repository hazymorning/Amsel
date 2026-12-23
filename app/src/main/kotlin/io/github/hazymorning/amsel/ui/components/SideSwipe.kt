package io.github.hazymorning.amsel.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.ui.theme.Motion
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val GoDistance = 64.dp

private const val FOLLOW = 0.6f

private const val FAINTEST = 0.4f

private const val GOING_MS = 2_000L

@Stable
class SideSwipeState internal constructor(
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val goPx: Float,
) {
    private var travel by mutableFloatStateOf(0f)
    private var shown by mutableFloatStateOf(1f)

    private var from = 0f
    private var settling: Job? = null
    private var forgetting: Job? = null

    internal var going = 0
        private set

    internal var enabled = true
    internal var rtl = false

    internal var holds = false

    internal var onGo: (forward: Boolean) -> Unit = {}

    val follow: Modifier = Modifier.graphicsLayer {
        translationX = travel
        alpha = shown
    }

    val detect: Modifier = Modifier.pointerInput(this) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!enabled) return@awaitEachGesture
            from = travel
            val first = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                change.consume()
                drag(over)
            } ?: return@awaitEachGesture
            val released = horizontalDrag(first.id) { change ->
                drag(change.positionChange().x)
                change.consume()
            }
            if (released) release() else rest()
        }
    }

    private fun drag(dx: Float) {
        settling?.cancel()
        travel += dx * FOLLOW
        shown = 1f - (abs(travel) / (goPx * 2 * FOLLOW)).coerceIn(0f, 1f - FAINTEST)
    }

    private fun release() {
        val moved = travel - from
        val forward = (moved < 0) != rtl
        if (abs(moved) >= goPx * FOLLOW) {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            going = if (forward) 1 else -1
            forgetting?.cancel()
            forgetting = scope.launch {
                delay(GOING_MS)
                going = 0
                if (holds) rest()
            }
            onGo(forward)
            if (holds) return leave()
        }
        rest()
    }

    private fun leave() = settle {
        val out = (travel - from).sign * goPx * 2 * FOLLOW
        launch { animate(shown, FAINTEST, animationSpec = Motion.effects()) { value, _ -> shown = value } }
        animate(travel, out, animationSpec = Motion.spatial()) { value, _ -> travel = value }
    }

    private fun settle(to: suspend CoroutineScope.() -> Unit) {
        settling?.cancel()
        settling = scope.launch(block = to)
    }

    private fun rest() = settle {
        launch { animate(shown, 1f, animationSpec = Motion.effects()) { value, _ -> shown = value } }
        animate(travel, 0f, animationSpec = Motion.spatialSlow()) { value, _ -> travel = value }
    }

    internal fun enter() = settle {
        going = 0
        travel = 0f
        shown = if (holds) FAINTEST else 0f
        launch { animate(shown, 1f, animationSpec = Motion.effects()) { value, _ -> shown = value } }
        animate(travel, 0f, animationSpec = Motion.spatial()) { value, _ -> travel = value }
    }
}

@Composable
fun <T> rememberSideSwipeState(
    selected: T,
    order: List<T>? = null,
    enabled: Boolean,
    onGo: (forward: Boolean) -> Unit,
): SideSwipeState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipe = remember(density, haptics) {
        with(density) { SideSwipeState(scope, haptics, GoDistance.toPx()) }
    }
    SideEffect {
        swipe.enabled = enabled
        swipe.rtl = rtl
        swipe.holds = order != null
        swipe.onGo = onGo
    }
    var last by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (selected == last) return@LaunchedEffect
        val step = order?.let { stepBetween(it, last, selected, swipe.going) } ?: swipe.going
        last = selected
        if (step != 0) swipe.enter()
    }
    return swipe
}

internal fun <T> stepBetween(order: List<T>, from: T, to: T, going: Int): Int {
    val start = order.indexOf(from)
    if (going != 0 && start >= 0 && order[(start + going).mod(order.size)] == to) return going
    return (order.indexOf(to) - start).sign
}
