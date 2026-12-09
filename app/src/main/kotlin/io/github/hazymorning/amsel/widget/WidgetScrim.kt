package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.scale
import kotlin.math.roundToInt

/**
 * The cover's deep colour ([CoverScheme.deep]) over an Art widget's cover, as Android's media controls lay theirs:
 * [side] thick behind the words, thinning across the widget to [floor], each as thin as the cover allows.
 */
class WidgetScrim internal constructor(val colour: Int, val floor: Float, val side: Float) {
    private val fromLeft by lazy { strip(left = true) }
    private val fromRight by lazy { strip(left = false) }

    /** A strip the widget stretches over itself, thickest at the [left] side or at the right. */
    fun fade(left: Boolean): Bitmap = if (left) fromLeft else fromRight

    private fun strip(left: Boolean): Bitmap {
        val pixels = IntArray(STRIP) { x ->
            val across = x / (STRIP - 1f)
            val far = if (left) across else 1f - across
            val eased = far * far * (3 - 2 * far)
            val alpha = side - (side - floor) * eased
            ColorUtils.setAlphaComponent(colour, (alpha * OPAQUE).roundToInt())
        }
        return Bitmap.createBitmap(pixels, STRIP, 1, Bitmap.Config.ARGB_8888)
    }

    internal companion object {
        /** Over the cover's lightest tenth, [CoverScheme.quiet] keeps 3:1 as a glyph and 4.5:1 as words. */
        fun of(cover: Bitmap, scheme: CoverScheme): WidgetScrim {
            val small = cover.scale(SAMPLE, SAMPLE)
            val pixels = IntArray(SAMPLE * SAMPLE)
            small.getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
            val light = pixels.sortedBy(ColorUtils::calculateLuminance)[pixels.size * LIGHT / 10]
            val floor = least(light, scheme, GLYPHS, LEAST_FLOOR, MOST_FLOOR)
            return WidgetScrim(scheme.deep, floor, least(light, scheme, WORDS, maxOf(floor, LEAST_SIDE), MOST_SIDE))
        }

        /** The least of [scheme]'s deep colour over [light], from [from] up to [to], that keeps its quiet at [ratio]. */
        private fun least(light: Int, scheme: CoverScheme, ratio: Double, from: Float, to: Float): Float {
            var alpha = from
            while (alpha < to && ColorUtils.calculateContrast(scheme.quiet, over(light, scheme.deep, alpha)) < ratio) {
                alpha += STEP
            }
            return alpha.coerceAtMost(to)
        }

        // Blending rounds the alpha down, which calculateContrast refuses.
        private fun over(light: Int, colour: Int, alpha: Float) =
            ColorUtils.blendARGB(light, colour, alpha) or OPAQUE_BLACK
    }
}

/** Wide enough that the stretched strip shows no steps. */
private const val STRIP = 128
private const val OPAQUE = 255
private const val OPAQUE_BLACK = 0xFF000000.toInt()

/** WCAG's least for icons and for text. */
private const val GLYPHS = 3.0
private const val WORDS = 4.5

private const val STEP = 0.02f
private const val SAMPLE = 32

/** In tenths, from the darkest. */
private const val LIGHT = 9

/** Enough colour that the cover reads as one with it; at most so much that the cover still shows. */
private const val LEAST_FLOOR = 0.3f
private const val MOST_FLOOR = 0.85f
private const val LEAST_SIDE = 0.75f
private const val MOST_SIDE = 0.95f
