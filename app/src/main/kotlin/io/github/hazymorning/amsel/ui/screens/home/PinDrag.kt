package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.ui.components.moved
import io.github.hazymorning.amsel.ui.theme.Motion
import kotlin.math.floor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

internal data class SlotGrid(
    val columns: Int,
    val cell: Int,
    val height: Int,
    val gap: Int,
    val origin: Int,
    val count: Int,
) {
    data class Spec(val columns: Int, val cell: Dp, val gap: Dp, val origin: Dp)

    private val rows: Int get() = (count + columns - 1) / columns

    val width: Int get() = origin * 2 + count * cell + (count - 1).coerceAtLeast(0) * gap

    val totalHeight: Int get() = rows * height + (rows - 1).coerceAtLeast(0) * gap

    val size: Size get() = Size(cell.toFloat(), height.toFloat())

    fun at(index: Int): Offset {
        val i = index.coerceAtLeast(0)
        return Offset((origin + i % columns * (cell + gap)).toFloat(), (i / columns * (height + gap)).toFloat())
    }

    fun nearest(centre: Offset): Int {
        if (count == 0) return 0
        val column = floor((centre.x - origin + gap / 2f) / (cell + gap)).toInt().coerceIn(0, columns - 1)
        val row = floor((centre.y + gap / 2f) / (height + gap)).toInt().coerceIn(0, rows - 1)
        return (row * columns + column).coerceIn(0, count - 1)
    }
}

@Stable
internal class PinDragState(private val scope: CoroutineScope) {
    private var order by mutableStateOf(emptyList<String>())
    private var before = emptyList<String>()
    private var at by mutableStateOf(Offset.Zero)
    private var slots = SlotGrid(columns = 1, cell = 0, height = 0, gap = 0, origin = 0, count = 0)
    private val shown = HashMap<String, Animatable<Offset, AnimationVector2D>>()
    private val targets = HashMap<String, Offset>()

    var dragging by mutableStateOf<String?>(null)
        private set

    var moved = false
        private set

    var origin = Offset.Zero

    fun sync(keys: List<String>) {
        if (dragging == null) order = keys
    }

    fun measured(next: SlotGrid) {
        if (next == slots) return
        slots = next
        if (dragging == null) {
            shown.clear()
            targets.clear()
        }
    }

    private fun arranged(keys: List<String>): List<String> =
        order.takeIf { it.size == keys.size && it.toSet() == keys.toSet() } ?: keys

    fun position(key: String, keys: List<String>): Offset {
        if (key == dragging) return at
        val slot = slots.at(arranged(keys).indexOf(key))
        val glide = shown.getOrPut(key) { Animatable(slot, Offset.VectorConverter) }
        if (targets[key] != slot) {
            targets[key] = slot
            scope.launch { glide.animateTo(slot, Motion.spatialFast()) }
        }
        return glide.value
    }

    fun start(key: String) {
        before = order
        at = shown[key]?.value ?: slots.at(order.indexOf(key))
        moved = false
        dragging = key
    }

    fun move(by: Offset) {
        moved = true
        moveBy(by)
    }

    fun moveBy(by: Offset) {
        at += by
        val from = order.indexOf(dragging ?: return)
        val to = slots.nearest(at + slots.size.center)
        if (from >= 0 && to != from) order = order.moved(from, to)
    }

    fun end(): List<String>? {
        val key = dragging ?: return null
        val slot = slots.at(order.indexOf(key))
        val glide = shown.getOrPut(key) { Animatable(at, Offset.VectorConverter) }
        targets[key] = slot
        val from = at
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            glide.snapTo(from)
            glide.animateTo(slot, Motion.spatialFast())
        }
        dragging = null
        return order.takeIf { it != before }
    }

    fun box(): Rect? = if (dragging == null) null else Rect(origin + at, slots.size)
}

@Stable
internal class DragScrollArea(
    private val scroll: ScrollableState,
    private val vertical: Boolean,
    private val underBars: () -> PaddingValues = { PaddingValues() },
) {
    private var bounds = Rect.Zero

    val modifier = Modifier.onGloballyPositioned { bounds = it.boundsInWindow() }

    suspend fun scrollNear(box: Rect, density: Density): Offset {
        val (start, end) = with(density) {
            if (vertical) {
                val bars = underBars()
                bounds.top + bars.calculateTopPadding().toPx() to bounds.bottom - bars.calculateBottomPadding().toPx()
            } else {
                bounds.left to bounds.right
            }
        }
        if (start >= end) return Offset.Zero
        val edge = with(density) { CarryEdge.toPx() }
        val middle = if (vertical) box.center.y else box.center.x
        val near = when {
            middle > end - edge -> (middle - (end - edge)) / edge
            middle < start + edge -> (middle - (start + edge)) / edge
            else -> return Offset.Zero
        }
        val scrolled = scroll.scrollBy(with(density) { CarrySpeed.toPx() } * near.coerceIn(-1f, 1f))
        return if (vertical) Offset(0f, scrolled) else Offset(scrolled, 0f)
    }
}

private val CarryEdge = 64.dp

private val CarrySpeed = 8.dp
