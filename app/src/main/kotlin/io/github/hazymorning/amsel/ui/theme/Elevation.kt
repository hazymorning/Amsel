package io.github.hazymorning.amsel.ui.theme

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.core.graphics.withTranslation

class ShadowLayer(val drop: Dp, val blur: Dp, val spread: Dp, val color: Color)

enum class Elevation(vararg val shades: ShadowLayer) {
    Cover(
        ShadowLayer(drop = 1.dp, blur = 2.dp, spread = 0.dp, color = Umber.copy(alpha = 0.05f)),
        ShadowLayer(drop = 24.dp, blur = 48.dp, spread = (-24).dp, color = Umber.copy(alpha = 0.38f)),
    ),
    Button(ShadowLayer(drop = 6.dp, blur = 16.dp, spread = (-8).dp, color = Color(0xFF1E1D19).copy(alpha = 0.4f))),
    ;

    val overflow: Dp get() = shades.maxOf { it.spread + it.drop + it.blur * BLUR_OVERFLOW }
}

private val Umber = Color(0xFF3C3018)

fun Modifier.elevationShadow(shape: Shape, elevation: Elevation): Modifier = drawWithCache {
    val layers = elevation.shades.map { shade ->
        val grow = shade.spread.toPx()
        val outline = shape.createOutline(Size(size.width + 2 * grow, size.height + 2 * grow), layoutDirection, this)
        val path = Path().apply { addOutline(outline) }.asAndroidPath()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = shade.color.toArgb()
            val sigma = shade.blur.toPx() / 2
            if (sigma > 0.5f) maskFilter = BlurMaskFilter((sigma - 0.5f) / BLUR_SIGMA, BlurMaskFilter.Blur.NORMAL)
        }
        Triple(path, paint, -grow to shade.drop.toPx() - grow)
    }
    onDrawBehind {
        drawIntoCanvas {
            for ((path, paint, offset) in layers) {
                it.nativeCanvas.withTranslation(offset.first, offset.second) { drawPath(path, paint) }
            }
        }
    }
}

fun Modifier.extendForShadow(elevation: Elevation, layers: Modifier): Modifier = layout { measurable, constraints ->
    val overflow = elevation.overflow.roundToPx()
    val placeable = measurable.measure(constraints.offset(2 * overflow, 2 * overflow))
    layout(placeable.width - 2 * overflow, placeable.height - 2 * overflow) { placeable.place(-overflow, -overflow) }
}.then(layers).padding(elevation.overflow)

private const val BLUR_SIGMA = 0.57735f
private const val BLUR_OVERFLOW = 1.5f
