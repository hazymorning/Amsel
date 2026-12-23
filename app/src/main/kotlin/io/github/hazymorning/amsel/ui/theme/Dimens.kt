package io.github.hazymorning.amsel.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max

object Keyline {
    val Margin = 24.dp
}

object Fade {
    val Long = 24.dp

    val Short = 16.dp
}

object Space {
    val S1 = 4.dp
    val S2 = 8.dp
    val S3 = 12.dp
    val S4 = 16.dp
    val S6 = 24.dp
    val S8 = 32.dp
    val S10 = 40.dp
    val S12 = 48.dp
    val S16 = 64.dp

    val Line = 4.dp

    val Part = 8.dp

    val Caption = 14.dp

    val LabelToContent = 18.dp

    val Tiles = 16.dp

    val SmallTiles = 12.dp

    val Sibling = 16.dp

    val Group = 24.dp

    val BeforeList = 32.dp

    val HeaderToList = 48.dp

    val HeaderToContent = 24.dp

    val HeaderToRows = 16.dp

    val SheetEdge = 32.dp

    val HeadingToRow = 24.dp

    val SectionToHeader = 48.dp

    val TileRows = 32.dp

    val ListEnd = 40.dp

    val BandInset = 8.dp

    val BandText = 16.dp
}

private const val PROXIMITY = 1.25f

fun Density.groupAfter(style: TextStyle): Dp = max(Space.Group, (lineHeight(style) - capHeight(style)) * PROXIMITY)

fun Density.spaced(gap: Dp): Dp = gap * fontScale.coerceIn(1f, MAX_SPACE_SCALE)

private const val MAX_SPACE_SCALE = 1.3f

object Sizes {
    val TouchTarget = 48.dp

    val IconSmall = 16.dp
    val Icon = 24.dp
    val IconLarge = 32.dp

    val RowHeight = 72.dp
    val RowArt = 56.dp

    val Lead = 24.dp

    val CompactRowHeight = 56.dp
    val TwoLineRowHeight = 64.dp

    val TopBarHeight = 56.dp

    val DockArt = 48.dp

    val SpeakerPill = 44.dp

    val ProgressLine get() = SliderTrack

    val PlayButton = 72.dp

    val PagePlayButton = 56.dp

    val ToggleDot = 4.dp
    val ToggleDotGap = 4.dp

    val ButtonHeight = 48.dp

    val PillHeight = 36.dp
    val ChipHeight = PillHeight
    val FieldHeight = 48.dp

    val SliderTrack = 4.dp

    val Thumb = 12.dp
    val ThumbHeld = 20.dp

    val Measure = 280.dp

    val Hairline = 1.dp

    val SpinnerStroke = 1.5.dp

    val SkeletonLine = 144.dp

    fun tile(pageWidth: Dp): Dp = peeking(pageWidth, Space.Tiles, least = 2, most = TileMax)

    fun bigTile(pageWidth: Dp): Dp = widestUpTo(BigTileMax, least = 2) { n ->
        (pageWidth - Keyline.Margin * 2 - Space.Tiles * (n - 1)) / n
    }

    fun smallTile(pageWidth: Dp): Dp = peeking(pageWidth, Space.SmallTiles, least = 3, most = SmallTileMax)

    private fun peeking(width: Dp, gap: Dp, least: Int, most: Dp): Dp = widestUpTo(most, least) { n ->
        (width - Keyline.Margin - gap * n) * 3 / (3 * n + 1)
    }

    private fun widestUpTo(most: Dp, least: Int, widthOf: (count: Int) -> Dp): Dp =
        generateSequence(least) { it + 1 }.map(widthOf).first { it <= most }

    private val TileMax = 200.dp
    private val BigTileMax = 240.dp
    private val SmallTileMax = 136.dp

    val Rail = 80.dp

    fun pageColumn(pageWidth: Dp): Dp = (pageWidth - Keyline.Margin * 2).coerceAtMost(PageColumnMax)

    private val PageColumnMax = 480.dp

    fun pageCover(pageWidth: Dp): Dp = pageColumn(pageWidth) * 3 / 4

    val GridTileMin = 144.dp
}

object Radius {
    val Thumb = 8.dp

    val Tile = 12.dp

    val Large = 16.dp

    fun cover(side: Dp): Dp = if (side < 200.dp) Thumb else Large

    fun caption(side: Dp): Dp = under(cover(side))

    fun under(radius: Dp): Dp = radius / 2
}

object Shapes {
    fun cover(side: Dp): Shape = SmoothShape(Radius.cover(side))

    val Thumb: Shape = SmoothShape(Radius.Thumb)

    val Tile: Shape = SmoothShape(Radius.Tile)

    val Band: Shape = SmoothShape(Radius.Thumb + Space.BandInset)

    val Pill: Shape = RoundedCornerShape(CappedHalfCorner(32.dp))

    val Circle: Shape = CircleShape

    val Sheet: Shape = SmoothShape.top(Radius.Large)
}

private class CappedHalfCorner(private val max: Dp) : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float =
        minOf(shapeSize.height / 2, with(density) { max.toPx() })
}
