package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt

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
        fun alpha(along: Float): Float {
            val t = along.coerceIn(0f, 1f)
            return FAR + (NEAR - FAR) * (1 - t * t * (3 - 2 * t))
        }

        /** Under the colour the cover is toned so every glyph keeps 3:1 over it. */
        fun lift(ground: Int): Int = Color.rgb(
            (Color.red(ground) * LIFT).roundToInt(),
            (Color.green(ground) * LIFT).roundToInt(),
            (Color.blue(ground) * LIFT).roundToInt(),
        )

        val dim: Int = (DIM * OPAQUE).roundToInt().let { Color.rgb(it, it, it) }

        fun toned(cover: Bitmap, lift: Int, dim: Int): Bitmap {
            val filter =
                if (lift == Color.TRANSPARENT) LightingColorFilter(dim, 0) else LightingColorFilter(lift.inv(), lift)
            val toned = createBitmap(cover.width, cover.height)
            Canvas(toned).drawBitmap(cover, 0f, 0f, Paint().apply { colorFilter = filter })
            return toned
        }

        private const val NEAR = 0.95f
        private const val FAR = 0.15f
        private const val LIFT = 0.6f
        private const val DIM = 0.42f

        private val masks = LruCache<WidgetFade, Bitmap>(KEPT)
    }
}

private const val SIDE = 64
private const val KEPT = 4
private const val HALF = 0.5f
private const val OPAQUE = 255
