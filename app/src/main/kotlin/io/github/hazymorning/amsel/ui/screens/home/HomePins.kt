package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.ui.components.MediaRow
import io.github.hazymorning.amsel.ui.components.MediaTile
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.holdToMove
import io.github.hazymorning.amsel.ui.components.moveActions
import io.github.hazymorning.amsel.ui.components.moved
import io.github.hazymorning.amsel.ui.components.overhang
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Motion
import kotlin.math.roundToInt

@Composable
internal fun PinArrangement(
    section: SectionUi,
    onOpen: (MediaUi) -> Unit,
    onArrange: (List<String>) -> Unit,
    home: DragScrollArea,
) {
    val keys = section.items.map { it.key }
    val scope = rememberCoroutineScope()
    val drag = remember { PinDragState(scope) }
    LaunchedEffect(keys) { drag.sync(keys) }
    val shelfScroll = rememberScrollState()
    val shelf = remember(section.layout) { DragScrollArea(shelfScroll, vertical = false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val (slots, frame) = when (section.layout) {
            SectionLayout.Grid -> {
                val (columns, cell) = cardCells(maxWidth - Keyline.Margin * 2)
                SlotGrid.Spec(columns, cell, CardGap, Keyline.Margin) to Modifier
            }

            SectionLayout.List -> SlotGrid.Spec(columns = 1, cell = maxWidth, gap = 0.dp, origin = 0.dp) to
                Modifier.overhang(bottom = rowGlyphBottom(RowLead.Cover, twoLines = true))

            else -> SlotGrid.Spec(keys.size, tileWidth(section.layout), tileGap(section.layout), Keyline.Margin) to
                Modifier.fillMaxWidth().then(shelf.modifier).horizontalScroll(shelfScroll)
        }
        PinSlots(drag, keys, slots, frame) {
            section.items.forEachIndexed { index, item ->
                key(item.key) { Pin(item, index, keys, section, drag, onOpen, onArrange) }
            }
        }
    }
    val carrying = drag.dragging != null
    val density = LocalDensity.current
    LaunchedEffect(carrying, density, home, shelf) {
        while (carrying) {
            withFrameNanos {}
            val box = drag.box()?.takeIf { drag.moved } ?: continue
            for (area in listOf(home, shelf)) {
                val by = area.scrollNear(box, density)
                if (by != Offset.Zero) drag.moveBy(by)
            }
        }
    }
}

@Composable
private fun Pin(
    item: MediaUi,
    index: Int,
    keys: List<String>,
    section: SectionUi,
    drag: PinDragState,
    onOpen: (MediaUi) -> Unit,
    onArrange: (List<String>) -> Unit,
) {
    val lifted = drag.dragging == item.key
    val scale by animateFloatAsState(if (lifted) LIFT else 1f, Motion.press(), label = "lift")
    val moves = moveActions(index, keys.indices, R.string.move_earlier, R.string.move_later) {
        onArrange(keys.moved(index, it))
    }
    val modifier = Modifier
        .holdToMove(
            onStart = { drag.start(item.key) },
            onMove = drag::move,
            onEnd = { drag.end()?.let(onArrange) },
        )
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .semantics { customActions = moves }
    val open = { onOpen(item) }
    when (section.layout) {
        SectionLayout.Grid -> HomeCard(item, open, onMore = null, modifier)
        SectionLayout.Cards -> ListeningCard(item, open, onMore = null, modifier)
        SectionLayout.List -> MediaRow(item, open, onMore = null, modifier)
        else -> MediaTile(item, open, onMore = null, modifier, twoLines = section.option.twoLineCaptions)
    }
}

@Composable
private fun PinSlots(
    drag: PinDragState,
    keys: List<String>,
    slots: SlotGrid.Spec,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier.onGloballyPositioned { drag.origin = it.positionInWindow() }) { measurables, constraints ->
        val cell = slots.cell.roundToPx()
        val placeables = measurables.map { it.measure(Constraints(minWidth = cell, maxWidth = cell)) }
        val grid = SlotGrid(
            columns = slots.columns,
            cell = cell,
            height = placeables.maxOfOrNull { it.height } ?: 0,
            gap = slots.gap.roundToPx(),
            origin = slots.origin.roundToPx(),
            count = keys.size,
        )
        drag.measured(grid)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else maxOf(grid.width, constraints.minWidth)
        layout(width, grid.totalHeight) {
            placeables.forEachIndexed { i, placeable ->
                val key = keys.getOrNull(i) ?: return@forEachIndexed
                val at = drag.position(key, keys)
                placeable.place(at.x.roundToInt(), at.y.roundToInt(), zIndex = if (drag.dragging == key) 1f else 0f)
            }
        }
    }
}

private const val LIFT = 1.04f
