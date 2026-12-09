package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt

/**
 * Fade's colour over the whole cover, diagonally from the words' corner: nearly solid behind the words, easing
 * across the widget to a trace at the far corner. A white mask the widget stretches over itself and tints with
 * its ground.
 */
internal data class WidgetFade(val fromRight: Boolean, val fromBottom: Boolean) {
    fun mask(): Bitmap = masks.get(this) ?: draw().also { masks.put(this, it) }

    private fun draw(): Bitmap {
        val pixels = IntArray(SIDE * SIDE) { i ->
            val x = (i % SIDE + HALF) / SIDE
            val y = (i / SIDE + HALF) / SIDE
            val along = ((if (fromRight) 1 - x else x) + (if (fromBottom) 1 - y else y)) / 2
            ColorUtils.setAlphaComponent(Color.WHITE, (alpha(along) * OPAQUE).roundToInt())
        }
        return Bitmap.createBitmap(pixels, SIDE, SIDE, Bitmap.Config.ARGB_8888)
    }

    companion object {
        /** The colour's share over the cover [along] the diagonal, from the words' corner (0) to the far one (1). */
        fun alpha(along: Float): Float {
            val t = along.coerceIn(0f, 1f)
            return FAR + (NEAR - FAR) * (1 - t * t * (3 - 2 * t))
        }

        /**
         * Under the colour the cover is toned so every glyph keeps 3:1 over it: by day its shadows rise to a share
         * of the ground (screen), at night its lights dim to a grey (multiply).
         */
        fun lift(ground: Int): Int = Color.rgb(
            (Color.red(ground) * LIFT).roundToInt(),
            (Color.green(ground) * LIFT).roundToInt(),
            (Color.blue(ground) * LIFT).roundToInt(),
        )

        val dim: Int = (DIM * OPAQUE).roundToInt().let { Color.rgb(it, it, it) }

        /** Before Android 12 no tint blends so: the cover itself is toned, by [lift] then [dim], either clear. */
        fun toned(cover: Bitmap, lift: Int, dim: Int): Bitmap {
            val rows = CHANNELS.flatMapIndexed { channel, shift ->
                val rise = if (Color.alpha(lift) == 0) 0f else (lift shr shift and BYTE) / OPAQUE.toFloat()
                val keep = if (Color.alpha(dim) == 0) 1f else (dim shr shift and BYTE) / OPAQUE.toFloat()
                List(MATRIX_ROW) { column ->
                    when (column) {
                        channel -> keep * (1 - rise)
                        MATRIX_ROW - 1 -> OPAQUE * keep * rise
                        else -> 0f
                    }
                }
            }
            val matrix = ColorMatrix((rows + listOf(0f, 0f, 0f, 1f, 0f)).toFloatArray())
            val toned = createBitmap(cover.width, cover.height)
            Canvas(toned).drawBitmap(cover, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
            return toned
        }

        private const val NEAR = 0.95f
        private const val FAR = 0.15f
        private const val LIFT = 0.6f
        private const val DIM = 0.42f

        private val masks = LruCache<WidgetFade, Bitmap>(KEPT)
    }
}

/** Stretched over the widget, which filters it smooth. */
private const val SIDE = 64
private const val KEPT = 4
private const val HALF = 0.5f
private const val OPAQUE = 255
private const val BYTE = 0xFF
private const val MATRIX_ROW = 5

/** Red, green and blue, by their shift in an ARGB colour. */
private val CHANNELS = listOf(16, 8, 0)
