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
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withClip
import io.github.hazymorning.amsel.ui.theme.HAIRLINE_ALPHA
import io.github.hazymorning.amsel.ui.theme.Shapes
import kotlin.math.roundToInt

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

    /**
     * [source] as Dots' cover: a grid of round dots in [ink] on a faint plate of it, in the cover's corners. Each dot
     * is as strong as the cover is light there, or with [dark] as it is dark, in five steps; the darkest still shows.
     */
    fun dotted(source: Bitmap, px: Int, density: Float, ink: Int, dark: Boolean): Bitmap {
        val out = createBitmap(px, px)
        val path = outline(px, px, density) ?: return out
        val count = (px / density / DOT_PITCH).roundToInt().coerceIn(LEAST_DOTS, MOST_DOTS)
        val levels = lightness(centerSquare(source), count)
        val pitch = px.toFloat() / count
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(out).withClip(path) {
            paint.color = ColorUtils.setAlphaComponent(ink, (PLATE * OPAQUE).roundToInt())
            drawPath(path, paint)
            for (i in levels.indices) {
                val level = if (dark) 1 - levels[i] else levels[i]
                val stepped = (level * STEPS).roundToInt() / STEPS.toFloat()
                paint.color = ColorUtils.setAlphaComponent(ink, ((UNLIT + (1 - UNLIT) * stepped) * OPAQUE).roundToInt())
                drawCircle((i % count + HALF) * pitch, (i / count + HALF) * pitch, pitch * DOT / 2, paint)
            }
        }
        return out
    }

    /** Oklab lightness over a [count] by [count] grid, spread from the cover's darkest to its lightest. */
    private fun lightness(square: Bitmap, count: Int): FloatArray {
        val side = count * SAMPLES
        val small = square.scale(side, side)
        val pixels = IntArray(side * side)
        small.getPixels(pixels, 0, side, 0, 0, side, side)
        val cells = FloatArray(count * count)
        for (i in pixels.indices) {
            val cell = i / side / SAMPLES * count + i % side / SAMPLES
            cells[cell] += oklab(pixels[i])[0].toFloat() / (SAMPLES * SAMPLES)
        }
        val sorted = cells.sorted()
        val low = sorted[(sorted.size * EDGE).toInt()]
        val high = sorted[(sorted.size * (1 - EDGE)).toInt()]
        val range = maxOf(high - low, LEAST_RANGE)
        return FloatArray(cells.size) { ((cells[it] - low) / range).coerceIn(0f, 1f) }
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

/** Dots' cover for each of Amsel's themes: dark ink by day, light at night. */
class DottedCover(val day: Bitmap, val night: Bitmap)

/** In dp: about Nothing's dot grids; fewer dots read as a pattern, not a picture, and more as a photo. */
private const val DOT_PITCH = 4.5f
private const val LEAST_DOTS = 12
private const val MOST_DOTS = 32

/** A dot's width as a share of the pitch, and the strength of the darkest dot and of the plate under all. */
private const val DOT = 0.74f
private const val UNLIT = 0.12f
private const val PLATE = 0.06f
private const val STEPS = 4
private const val SAMPLES = 4
private const val EDGE = 0.03
private const val LEAST_RANGE = 0.15f
private const val HALF = 0.5f
private const val OPAQUE = 255
