package io.github.hazymorning.amsel.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Sizes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

@Stable
class ReorderState internal constructor(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val movable: (Any) -> Boolean,
    private val onSwap: (from: Any, to: Any) -> Unit,
    private val onDrop: (key: Any) -> Unit,
) {
    var draggingKey by mutableStateOf<Any?>(null)
        private set

    var settlingKey by mutableStateOf<Any?>(null)
        private set
    val settleOffset = Animatable(0f)

    internal val scrolls = Channel<Float>(Channel.CONFLATED)
    private var delta by mutableFloatStateOf(0f)
    private var startOffset by mutableIntStateOf(0)
    private var startIndex = -1

    private var pendingIndex: Int? = null

    private val dragged: LazyListItemInfo?
        get() = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggingKey }

    val draggingOffset: Float
        get() = dragged?.let { startOffset + delta - it.offset } ?: 0f

    fun isLifted(key: Any): Boolean = key == draggingKey || key == settlingKey

    fun offsetOf(key: Any): Float = when (key) {
        draggingKey -> draggingOffset
        settlingKey -> settleOffset.value
        else -> 0f
    }

    fun start(key: Any) {
        val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        draggingKey = key
        startOffset = info.offset
        startIndex = info.index
        pendingIndex = null
        delta = 0f
    }

    fun drag(dy: Float) {
        delta += dy
        val item = dragged ?: return
        if (pendingIndex != null && item.index != pendingIndex) return
        pendingIndex = null
        val top = item.offset + draggingOffset
        val bottom = top + item.size
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != item.key && movable(it.key) && swapsWith(top, bottom, it.index - item.index, it.offset, it.size)
        }
        if (target != null) {
            if (item.index == list.firstVisibleItemIndex || target.index == list.firstVisibleItemIndex) {
                list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
            }
            onSwap(item.key, target.key)
            pendingIndex = target.index
        } else {
            val overscroll = when {
                delta > 0 -> (bottom - list.layoutInfo.viewportEndOffset).coerceAtLeast(0f)
                delta < 0 -> (top - list.layoutInfo.viewportStartOffset).coerceAtMost(0f)
                else -> 0f
            }
            if (overscroll != 0f) scrolls.trySend(overscroll)
        }
    }

    fun end() {
        val key = draggingKey ?: return
        val endIndex = dragged?.index ?: startIndex
        val offset = draggingOffset
        draggingKey = null
        delta = 0f
        settlingKey = key
        scope.launch {
            settleOffset.snapTo(offset)
            settleOffset.animateTo(0f, Motion.spatial())
            if (settlingKey == key) settlingKey = null
        }
        if (endIndex != startIndex) onDrop(key)
    }
}

fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from == to || from !in indices || to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

internal fun swapsWith(top: Float, bottom: Float, step: Int, offset: Int, size: Int): Boolean = when (step) {
    1 -> bottom > offset + size / 2f
    -1 -> top < offset + size / 2f
    else -> false
}

@Composable
fun <T> rememberReorderState(
    list: LazyListState,
    order: MutableState<List<T>>,
    key: (T) -> Any,
    movable: (index: Int) -> Boolean = { true },
    onDrop: (item: T, to: Int) -> Unit,
): ReorderState {
    val scope = rememberCoroutineScope()
    val items by rememberUpdatedState(order)
    val canMove by rememberUpdatedState(movable)
    val drop by rememberUpdatedState(onDrop)
    val state = remember(list) {
        fun indexOf(dragged: Any) = items.value.indexOfFirst { key(it) == dragged }
        ReorderState(
            list,
            scope,
            movable = { dragged -> indexOf(dragged).let { it >= 0 && canMove(it) } },
            onSwap = { from, to -> items.value = items.value.moved(indexOf(from), indexOf(to)) },
            onDrop = { dragged -> indexOf(dragged).let { if (it >= 0) drop(items.value[it], it) } },
        )
    }
    LaunchedEffect(state) {
        for (by in state.scrolls) list.scrollBy(by)
    }
    return state
}

@Composable
fun Modifier.reorderable(item: LazyItemScope, state: ReorderState, key: Any): Modifier = if (state.isLifted(key)) {
    zIndex(1f).graphicsLayer { translationY = state.offsetOf(key) }
} else {
    with(item) { this@reorderable.animateItem() }
}

@Composable
fun DragHandle(
    state: ReorderState,
    key: Any,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Box(
        Modifier.reorderHandle(state, key).then(modifier).size(Sizes.TouchTarget).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        AlignedGlyph(R.drawable.ic_drag, tint = tint)
    }
}

private fun Modifier.reorderHandle(state: ReorderState, key: Any): Modifier = pointerInput(state, key) {
    detectDragGestures(
        onDragStart = { state.start(key) },
        onDrag = { change, amount ->
            change.consume()
            state.drag(amount.y)
        },
        onDragEnd = state::end,
        onDragCancel = state::end,
    )
}

@Composable
fun Modifier.holdToReorder(state: ReorderState, key: Any, enabled: Boolean = true): Modifier =
    holdToMove(enabled, onStart = { state.start(key) }, onMove = { state.drag(it.y) }, onEnd = state::end)

@Composable
fun Modifier.holdToMove(
    enabled: Boolean = true,
    onStart: () -> Unit,
    onMove: (Offset) -> Unit,
    onEnd: () -> Unit,
): Modifier {
    if (!enabled) return this
    val haptics = LocalHapticFeedback.current
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            start()
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == held.id }
                        ?: break
                    val moved = change.positionChange()
                    change.consume()
                    if (!change.pressed) break
                    if (moved != Offset.Zero) move(moved)
                }
            } finally {
                end()
            }
        }
    }
}
