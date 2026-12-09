package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

/**
 * Fade's colour over the cover, as a white strip the widget stretches over itself and tints with its ground:
 * solid from the words' edge until past them, then easing out, so the far side shows the cover as it is.
 */
internal data class WidgetFade(
    /** Down the widget rather than across it. */
    val vertical: Boolean,
    /** The words stand at the right or at the foot. */
    val fromEnd: Boolean,
    /** The share from the words' edge that stays solid, and the share over which the colour then eases out. */
    val solid: Float,
    val fade: Float,
) {
    fun strip(): Bitmap {
        val key = copy(solid = steps(solid), fade = steps(fade))
        return strips.get(key) ?: key.draw().also { strips.put(key, it) }
    }

    private fun draw(): Bitmap {
        val pixels = IntArray(LENGTH) { i ->
            val along = i / (LENGTH - 1f)
            val fromWords = if (fromEnd) 1f - along else along
            val t = ((fromWords - solid) / fade.coerceAtLeast(MIN_FADE)).coerceIn(0f, 1f)
            val alpha = 1f - t * t * (3 - 2 * t)
            ColorUtils.setAlphaComponent(WHITE, (alpha * OPAQUE).roundToInt())
        }
        return if (vertical) {
            Bitmap.createBitmap(pixels, 1, LENGTH, Bitmap.Config.ARGB_8888)
        } else {
            Bitmap.createBitmap(pixels, LENGTH, 1, Bitmap.Config.ARGB_8888)
        }
    }

    companion object {
        /** A wide widget's words keep within this share of its width, so its far side shows the cover. */
        const val WORDS_SHARE = 0.6f

        /** How far the colour eases out beyond the words, as a share of the widget. */
        const val EASE = 0.3f

        /** Where nothing is said, the colour rises from the foot to fade out near the top. */
        val Rising = WidgetFade(vertical = true, fromEnd = true, solid = 0f, fade = 0.8f)

        /** From this width over height the colour runs across a card, its words beside the cover. */
        const val ACROSS_FROM = 1.5f

        private fun steps(share: Float) = (share * STEPS).roundToInt() / STEPS.toFloat()

        private val strips = LruCache<WidgetFade, Bitmap>(KEPT)
    }
}

/** Wide enough that the stretched strip shows no steps. */
private const val LENGTH = 128
private const val STEPS = 100
private const val KEPT = 16
private const val MIN_FADE = 0.01f
private const val OPAQUE = 255
private const val WHITE = 0xFFFFFFFF.toInt()
