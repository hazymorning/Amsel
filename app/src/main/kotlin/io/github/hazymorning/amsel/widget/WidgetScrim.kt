package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.scale
import androidx.palette.graphics.Palette
import kotlin.math.roundToInt

/**
 * The cover's own colour over an Art widget's cover, laid as Android's media controls lay theirs: thickest behind
 * the words, where the cover still shows through, thinning across the widget to [floor] at the far side.
 */
class WidgetScrim internal constructor(val colour: Int, val floor: Float) {
    private val fromLeft by lazy { strip(left = true) }
    private val fromRight by lazy { strip(left = false) }

    /** A strip the widget stretches over itself, thickest at the [left] side or at the right. */
    fun fade(left: Boolean): Bitmap = if (left) fromLeft else fromRight

    private fun strip(left: Boolean): Bitmap {
        val pixels = IntArray(STRIP) { x ->
            val across = x / (STRIP - 1f)
            val far = if (left) across else 1f - across
            val eased = far * far * (3 - 2 * far)
            val alpha = WORDS_SIDE - (WORDS_SIDE - floor) * eased
            ColorUtils.setAlphaComponent(colour, (alpha * OPAQUE).roundToInt())
        }
        return Bitmap.createBitmap(pixels, STRIP, 1, Bitmap.Config.ARGB_8888)
    }

    internal companion object {
        fun of(cover: Bitmap): WidgetScrim {
            val colour = colourOf(cover)
            return WidgetScrim(colour, floorOf(cover, colour))
        }

        /** The cover's deep, vivid colour, as music widgets take it, deepened until light text keeps [CONTRAST]. */
        fun colourOf(cover: Bitmap): Int {
            // Palette's default filter drops browns and oranges (a guard for skin), as CoverColors notes.
            val palette = Palette.from(cover).maximumColorCount(PALETTE_COLOURS).clearFilters().generate()
            val swatch = palette.darkVibrantSwatch ?: palette.darkMutedSwatch ?: palette.dominantSwatch
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(swatch?.rgb ?: NEUTRAL, hsl)
            hsl[1] = hsl[1].coerceAtMost(MAX_SATURATION)
            var colour = ColorUtils.HSLToColor(hsl)
            while (ColorUtils.calculateContrast(WORDS, colour) < CONTRAST && hsl[2] > 0f) {
                hsl[2] = (hsl[2] - STEP).coerceAtLeast(0f)
                colour = ColorUtils.HSLToColor(hsl)
            }
            return colour
        }

        /** The least of [colour] over the cover's lightest tenth that keeps the buttons' glyphs at [GLYPHS]. */
        fun floorOf(cover: Bitmap, colour: Int): Float {
            val small = cover.scale(SAMPLE, SAMPLE)
            val pixels = IntArray(SAMPLE * SAMPLE)
            small.getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
            val light = pixels.sortedBy(ColorUtils::calculateLuminance)[pixels.size * LIGHT / 10]
            var floor = LEAST_FLOOR
            // Blending rounds the alpha down, which calculateContrast refuses.
            while (floor < MOST_FLOOR &&
                ColorUtils.calculateContrast(WORDS, ColorUtils.blendARGB(light, colour, floor) or OPAQUE_BLACK) < GLYPHS
            ) {
                floor += STEP
            }
            return floor.coerceAtMost(MOST_FLOOR)
        }
    }
}

/** Wide enough that the stretched strip shows no steps. */
private const val STRIP = 128
private const val OPAQUE = 255
private const val OPAQUE_BLACK = 0xFF000000.toInt()

private const val PALETTE_COLOURS = 16

/** widget_background_art: for a cover without colours to find. */
private const val NEUTRAL = 0xFF262824.toInt()

/** widget_words_dark at night, the dimmer of the two. */
private const val WORDS = 0xFFE6E5DE.toInt()

/** Enough that the quiet lines, at 72 % of the words' opacity, stay readable too. */
private const val CONTRAST = 7.0

/** WCAG's least for icons. */
private const val GLYPHS = 3.0

private const val MAX_SATURATION = 0.75f
private const val STEP = 0.02f
private const val SAMPLE = 32

/** In tenths, from the darkest. */
private const val LIGHT = 9

/** Enough colour that the cover reads as one with it; at most so much that the cover still shows. */
private const val LEAST_FLOOR = 0.3f
private const val MOST_FLOOR = 0.85f

/** Behind the words: the cover shows through, and the words keep 4.5:1 over white with a colour at [CONTRAST]. */
internal const val WORDS_SIDE = 0.88f
