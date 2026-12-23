package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.isSideBySide
import io.github.hazymorning.amsel.ui.theme.spaced
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun NowPlayingLayout(foot: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    val beside = isSideBySide()
    Layout(content, modifier) { measurables, constraints ->
        if (beside) placeBeside(measurables, constraints, foot) else placeStacked(measurables, constraints, foot)
    }
}

private class Steps(density: Density, foot: Dp) {
    private fun Density.step(gap: Dp) = spaced(gap).roundToPx()

    val top = density.step(BarToArt)
    val minTop = density.step(Space.S4)
    val minBelow = density.step(Space.S8)
    val bottom = with(density) { (foot - (Sizes.TouchTarget - Sizes.SpeakerPill) / 2).roundToPx() }
    val toInfo = density.step(ArtToTitle)
    val toLine = density.step(ArtistToLine)
    val toControls = density.step(LineToControls)
}

private class InfoColumn(density: Density, parts: List<Measurable>, private val start: Int, width: Int) {
    private val inner = with(density) { (Keyline.Margin + NowPlayingInset).roundToPx() }
    private val loose = Constraints(maxWidth = width)
    val info = parts[1].measure(loose)
    val seek = parts[2].measure(Constraints.fixedWidth((width - 2 * inner).coerceAtLeast(0)))
    val transport = parts[3].measure(loose)
    val footer = parts[4].measure(loose)
    val height = info.height + seek.height + transport.height

    fun place(scope: Placeable.PlacementScope, top: Int, toLine: Int, toControls: Int, footerTop: Int) = with(scope) {
        info.place(start, top)
        val seekTop = top + info.height + toLine
        seek.place(start + inner, seekTop)
        transport.place(start, seekTop + seek.height + toControls)
        footer.place(start, footerTop)
    }
}

private fun MeasureScope.placeStacked(parts: List<Measurable>, constraints: Constraints, foot: Dp): MeasureResult {
    val s = Steps(this, foot)
    val height = constraints.maxHeight
    val width = min(constraints.maxWidth, ColumnMax.roundToPx())
    val start = (constraints.maxWidth - width) / 2
    val column = InfoColumn(this, parts, start, width)
    val footerTop = height - s.bottom - column.footer.height
    val room = footerTop - s.minBelow - column.height - s.toInfo - s.toLine - s.toControls
    val side = min(width - Keyline.Margin.roundToPx() * 2, room - s.minTop).coerceAtLeast(0)
    val art = parts[0].measure(Constraints.fixed(side, side))
    val above = min(s.top, room - side).coerceAtLeast(s.minTop)
    return layout(constraints.maxWidth, height) {
        art.place(start + (width - side) / 2, above)
        column.place(this, above + side + s.toInfo, s.toLine, s.toControls, footerTop)
    }
}

private fun MeasureScope.placeBeside(parts: List<Measurable>, constraints: Constraints, foot: Dp): MeasureResult {
    val s = Steps(this, foot)
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val margin = Keyline.Margin.roundToPx()
    val half = (width - margin * 2 - BesideGap.roundToPx()) / 2
    val side = min(half, height - s.minTop - s.bottom).coerceAtLeast(0)
    val start = side + BesideGap.roundToPx()
    val column = InfoColumn(this, parts, start, width - start)
    val art = parts[0].measure(Constraints.fixed(side, side))
    val artTop = s.minTop + (height - s.minTop - s.bottom - side) / 2
    val footerTop = height - s.bottom - column.footer.height
    val room = footerTop - artTop - column.height
    val squeeze = (room.toFloat() / (s.toLine + s.toControls + s.minBelow)).coerceIn(MIN_SQUEEZE, 1f)
    val toLine = (s.toLine * squeeze).roundToInt()
    val toControls = (s.toControls * squeeze).roundToInt()
    val below = (s.minBelow * squeeze).roundToInt()
    val free = room - below - toLine - toControls
    return layout(width, height) {
        art.place(margin, artTop)
        column.place(this, artTop + (free / 2).coerceAtLeast(0), toLine, toControls, footerTop)
    }
}

private val BarToArt = 28.dp
private val ArtToTitle = 46.5.dp
private val ArtistToLine = 29.5.dp
private val LineToControls = 32.dp
private val FooterRoom = Keyline.Margin
private val OverButtons = Space.S3
private val ColumnMax = 600.dp

private val BesideGap = Space.S12

private const val MIN_SQUEEZE = 1f / 3

@Composable
internal fun footRoom(): Dp {
    val density = LocalDensity.current
    val inset = with(density) { WindowInsets.safeDrawing.getBottom(this).toDp() }
    val buttons = WindowInsets.tappableElement.getBottom(density) > 0
    return if (buttons) inset + OverButtons else maxOf(inset, FooterRoom)
}
