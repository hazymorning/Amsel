package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import io.github.hazymorning.amsel.ui.theme.HAIRLINE_ALPHA
import io.github.hazymorning.amsel.ui.theme.Shapes

/** RemoteViews offer no continuous-corner clip, so covers are drawn into bitmaps in their shape. */
object WidgetArt {
    /** [source] cropped from its middle to [px] by [height], in [Shapes.cover]'s corners with the cover hairline. */
    fun shaped(source: Bitmap, px: Int, density: Float, height: Int = px): Bitmap {
        val out = createBitmap(px, height)
        val path = outline(px, height, density) ?: return out
        val square = centerSquare(source)
        val scale = maxOf(px, height).toFloat() / square.width
        val shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(
                Matrix().apply {
                    setScale(scale, scale)
                    postTranslate((px - square.width * scale) / 2, (height - square.height * scale) / 2)
                },
            )
        }
        val canvas = Canvas(out)
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
        val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
            color = Color.argb((HAIRLINE_ALPHA * 255).toInt(), 0x19, 0x1A, 0x17)
        }
        canvas.withClip(path) { drawPath(path, hairline) }
        return out
    }

    /** The cover shape in white, for an ImageView tint (src_in) to colour. */
    fun blank(px: Int, density: Float): Bitmap {
        val out = createBitmap(px, px)
        val path = outline(px, px, density) ?: return out
        Canvas(out).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        return out
    }

    private fun outline(width: Int, height: Int, density: Float): Path? {
        val side = (minOf(width, height) / density).dp
        val size = Size(width.toFloat(), height.toFloat())
        val outline = Shapes.cover(side).createOutline(size, LayoutDirection.Ltr, Density(density))
        return (outline as? Outline.Generic)?.path?.asAndroidPath()
    }

    private fun centerSquare(source: Bitmap): Bitmap {
        val side = minOf(source.width, source.height)
        if (source.width == source.height) return source
        return Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    }
}
