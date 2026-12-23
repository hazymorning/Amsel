package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.Artwork
import io.github.hazymorning.amsel.ui.components.Words
import io.github.hazymorning.amsel.ui.components.trimStartBearing
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.rememberPress

private const val TITLE_MIN_EMS = 4.5f

internal val CardGap = Space.S2

private val CardPadding = Space.S3

@Composable
internal fun CardGrid(count: Int, card: @Composable (index: Int, modifier: Modifier) -> Unit) {
    BoxWithConstraints(Modifier.padding(horizontal = Keyline.Margin)) {
        val (columns, cell) = cardCells(maxWidth)
        Layout({ repeat(count) { card(it, Modifier) } }) { measurables, constraints ->
            val width = cell.roundToPx()
            val gap = CardGap.roundToPx()
            val rows = measurables.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }.chunked(columns)
            val heights = rows.map { row -> row.maxOf { it.height } }
            layout(constraints.maxWidth, heights.sum() + gap * (rows.size - 1).coerceAtLeast(0)) {
                var y = 0
                rows.forEachIndexed { r, row ->
                    row.forEachIndexed { c, placeable -> placeable.placeRelative(c * (width + gap), y) }
                    y += heights[r] + gap
                }
            }
        }
    }
}

@Composable
internal fun cardCells(width: Dp): Pair<Int, Dp> {
    val columns = cardColumns(width, with(LocalDensity.current) { MaterialTheme.typography.titleSmall.fontSize.toDp() })
    return columns to (width - CardGap * (columns - 1)) / columns
}

internal fun cardColumns(width: Dp, titleEm: Dp): Int {
    val titleRoom = (width - CardGap) / 2 - Sizes.RowArt - CardPadding * 2
    return if (titleRoom >= titleEm * TITLE_MIN_EMS) 2 else 1
}

@Composable
internal fun HomeCard(item: MediaUi, onClick: () -> Unit, onMore: (() -> Unit)?, modifier: Modifier) {
    val style = MaterialTheme.typography.titleSmall
    Row(
        modifier
            .heightIn(min = Sizes.RowArt)
            .clip(Shapes.Thumb)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(
                interactionSource = null,
                indication = rememberPress(shape = null),
                role = Role.Button,
                onClick = onClick,
                onLongClickLabel = onMore?.let { stringResource(R.string.more_options_for, item.title) },
                onLongClick = onMore,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(item.art, Modifier.size(Sizes.RowArt), item.kind, shape = RectangleShape, name = item.title)
        Words(
            item.title,
            style,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            modifier = Modifier.weight(1f).padding(horizontal = CardPadding).trimStartBearing(item.title, style),
        )
    }
}
