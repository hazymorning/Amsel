package io.github.hazymorning.amsel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.ui.theme.DISABLED_ALPHA
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.pressable
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
internal data class GlyphBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val mirrored: Boolean,
)

private const val GRID = 256f

@Immutable
internal class IconWeights(@DrawableRes val bold: Int, @DrawableRes val light: Int, @DrawableRes val heavy: Int? = null)

private const val REGULAR_LINE = 16f
private const val BOLD_LINE = 24f
private const val LIGHT_LINE = 12f
private const val HEAVY_LINE = 32f

private val LINE = 1.5.dp

@DrawableRes
internal fun weighted(@DrawableRes icon: Int, size: Dp): Int {
    val cuts = IconWeightsTable[icon] ?: return icon

    fun miss(line: Float) = abs((size * (line / GRID) - LINE).value)
    var best = icon
    var nearest = miss(REGULAR_LINE)
    if (miss(BOLD_LINE) < nearest) {
        best = cuts.bold
        nearest = miss(BOLD_LINE)
    }
    if (miss(LIGHT_LINE) < nearest) {
        best = cuts.light
        nearest = miss(LIGHT_LINE)
    }
    val heavy = cuts.heavy
    if (heavy != null && miss(HEAVY_LINE) < nearest) best = heavy
    return best
}

internal fun glyphBoundsOf(@DrawableRes icon: Int): GlyphBounds =
    IconBoundsTable[icon] ?: GlyphBounds(0f, 0f, GRID, GRID, false)

fun glyphWidth(@DrawableRes icon: Int, size: Dp = Sizes.Icon): Dp =
    glyphBoundsOf(weighted(icon, size)).let { size * ((it.right - it.left) / GRID) }

fun glyphHeight(@DrawableRes icon: Int, size: Dp): Dp =
    glyphBoundsOf(weighted(icon, size)).let { size * ((it.bottom - it.top) / GRID) }

@Composable
fun wordGlyph(style: TextStyle): Dp = with(LocalDensity.current) { style.fontSize.toDp() }

@Composable
fun wordCaret(style: TextStyle): Dp = wordGlyph(style) * CARET

private const val CARET = 0.82f

enum class GlyphEdge { Start, End, Centre }

@Composable
fun AlignedGlyph(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    tint: Color,
    size: Dp = Sizes.Icon,
    contentDescription: String? = null,
    trimHeight: Boolean = false,
) {
    val drawn = weighted(icon, size)
    val ink = glyphBoundsOf(drawn)
    Icon(
        painterResource(drawn),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .layout { measurable, constraints ->
                val box = size.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(box, box))
                val shift = glyphShift(box, ink, trimHeight)
                val width = (box * (ink.right - ink.left) / GRID).roundToInt()
                val height = if (trimHeight) (box * (ink.bottom - ink.top) / GRID).roundToInt() else box
                layout(width, height) {
                    if (ink.mirrored) placeable.placeRelative(-shift) else placeable.place(-shift)
                }
            }
            .size(size),
    )
}

private fun glyphShift(box: Int, ink: GlyphBounds, trimHeight: Boolean) = IntOffset(
    (box * ink.left / GRID).roundToInt(),
    if (trimHeight) {
        (box * ink.top / GRID).roundToInt()
    } else {
        (box * ((ink.top + ink.bottom) / 2 - GRID / 2) / GRID).roundToInt()
    },
)

internal fun Density.glyphPoint(@DrawableRes icon: Int, size: Dp, x: Float, y: Float, trimHeight: Boolean): Offset {
    val box = size.roundToPx()
    val shift = glyphShift(box, glyphBoundsOf(weighted(icon, size)), trimHeight)
    return Offset(box * x / GRID - shift.x, box * y / GRID - shift.y)
}

@Composable
fun IconAction(
    @DrawableRes icon: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    edge: GlyphEdge = GlyphEdge.Centre,
    tint: Color = LocalContentColor.current,
    size: Dp = Sizes.Icon,
    enabled: Boolean = true,
) {
    val spare = endReach(icon, size)
    Box(
        modifier
            .overhang(
                start = if (edge == GlyphEdge.Start) spare else 0.dp,
                end = if (edge == GlyphEdge.End) spare else 0.dp,
            )
            .size(Sizes.TouchTarget)
            .pressable(Shapes.Circle, enabled, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        contentAlignment = Alignment.Center,
    ) {
        AlignedGlyph(icon, tint = tint, size = size, contentDescription = contentDescription)
    }
}

fun endReach(@DrawableRes icon: Int, size: Dp = Sizes.Icon): Dp = (Sizes.TouchTarget - glyphWidth(icon, size)) / 2
