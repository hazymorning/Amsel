package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.isSideBySide
import io.github.hazymorning.amsel.ui.theme.spaced
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The cover above the controls, or beside them in a window on its side. Above them, on a short screen
 * the cover shrinks first and the steps below it stay fixed; beside them, the steps give way first.
 */
@Composable
internal fun NowPlayingLayout(foot: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val beside = isSideBySide()
    Layout(content, modifier) { measurables, constraints ->
        if (beside) placeBeside(measurables, constraints, foot) else placeStacked(measurables, constraints, foot)
    }
}

private class Steps(
    val top: Int,
    val minTop: Int,
    val minBelow: Int,
    val bottom: Int,
    val toInfo: Int,
    val toLine: Int,
    val toControls: Int,
)

private fun MeasureScope.steps(foot: Dp) = Steps(
    top = spaced(BarToArt).roundToPx(),
    minTop = spaced(Space.S4).roundToPx(),
    minBelow = spaced(Space.S8).roundToPx(),
    bottom = (foot - (Sizes.TouchTarget - Sizes.SpeakerPill) / 2).roundToPx(),
    toInfo = spaced(ArtToTitle).roundToPx(),
    toLine = spaced(ArtistToLine).roundToPx(),
    toControls = spaced(LineToControls).roundToPx(),
)

// A tall tablet's controls keep to a column, its cover no wider than the column.
private fun MeasureScope.column(width: Int) = min(width, ColumnMax.roundToPx())

private fun MeasureScope.placeStacked(measurables: List<Measurable>, constraints: Constraints, foot: Dp) = run {
    val s = steps(foot)
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val column = column(width)
    val start = (width - column) / 2
    val inner = (Keyline.Margin + NowPlayingInset).roundToPx()
    val loose = Constraints(maxWidth = column)
    val info = measurables[1].measure(loose)
    val seek = measurables[2].measure(Constraints.fixedWidth(column - 2 * inner))
    val transport = measurables[3].measure(loose)
    val footer = measurables[4].measure(loose)
    val words = s.toInfo + info.height + s.toLine + seek.height + s.toControls + transport.height
    val room = height - words - s.minBelow - footer.height - s.bottom
    val side = min(column - Keyline.Margin.roundToPx() * 2, room - s.minTop).coerceAtLeast(0)
    val art = measurables[0].measure(Constraints.fixed(side, side))
    val above = min(s.top, room - side).coerceAtLeast(s.minTop)
    layout(width, height) {
        var y = above
        art.place(start + (column - side) / 2, y)
        y += side + s.toInfo
        info.place(start, y)
        y += info.height + s.toLine
        seek.place(start + inner, y)
        y += seek.height + s.toControls
        transport.place(start, y)
        footer.place(start, height - s.bottom - footer.height)
    }
}

private fun MeasureScope.placeBeside(measurables: List<Measurable>, constraints: Constraints, foot: Dp) = run {
    val s = steps(foot)
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val margin = Keyline.Margin.roundToPx()
    val half = (width - margin * 2 - BesideGap.roundToPx()) / 2
    val side = min(half, height - s.minTop - s.bottom).coerceAtLeast(0)
    val inner = (Keyline.Margin + NowPlayingInset).roundToPx()
    // The controls' own margin lies inside their column, so the gap to the cover is [BesideGap].
    val start = margin + side + BesideGap.roundToPx() - margin
    val column = width - start
    val loose = Constraints(maxWidth = column)
    val info = measurables[1].measure(loose)
    val seek = measurables[2].measure(Constraints.fixedWidth((column - 2 * inner).coerceAtLeast(0)))
    val transport = measurables[3].measure(loose)
    val footer = measurables[4].measure(loose)
    val art = measurables[0].measure(Constraints.fixed(side, side))
    val artTop = s.minTop + (height - s.minTop - s.bottom - side) / 2
    val footerTop = height - s.bottom - footer.height
    // Short of room the steps between the words and the controls narrow, to a third at least.
    val fixed = info.height + seek.height + transport.height
    val gaps = s.toLine + s.toControls + s.minBelow
    val room = footerTop - artTop - fixed
    val squeeze = (room.toFloat() / gaps).coerceIn(MIN_SQUEEZE, 1f)
    val toLine = (s.toLine * squeeze).roundToInt()
    val toControls = (s.toControls * squeeze).roundToInt()
    val below = (s.minBelow * squeeze).roundToInt()
    val block = fixed + toLine + toControls
    layout(width, height) {
        art.place(margin, artTop)
        var y = artTop + ((footerTop - below - artTop - block) / 2).coerceAtLeast(0)
        info.place(start, y)
        y += info.height + toLine
        seek.place(start + inner, y)
        y += seek.height + toControls
        transport.place(start, y)
        footer.place(start, footerTop)
    }
}

// Bar to artwork, artwork to the title's cap top, the artist's baseline to the line, the line to the
// controls.
private val BarToArt = 28.dp
private val ArtToTitle = 46.5.dp
private val ArtistToLine = 29.5.dp
private val LineToControls = 32.dp
private val FooterRoom = Keyline.Margin
private val OverButtons = Space.S3
private val ColumnMax = 600.dp

/** From the cover beside the controls to their words' keyline, less the words' inset. */
private val BesideGap = Space.S12

private const val MIN_SQUEEZE = 1f / 3

// The footer's grounds are as far from the screen's bottom as from its sides, the gesture handle inside
// that gap (or its inset, if taller); above 3-button navigation, its height plus [OverButtons].
@Composable
internal fun footRoom(): Dp {
    val density = LocalDensity.current
    val inset = with(density) { WindowInsets.safeDrawing.getBottom(this).toDp() }
    val buttons = WindowInsets.tappableElement.getBottom(density) > 0
    return if (buttons) inset + OverButtons else maxOf(inset, FooterRoom)
}
