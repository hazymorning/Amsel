package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import androidx.core.graphics.scale

/**
 * Glow's backdrop: the cover blurred into a soft field of its own colours, its lightness kept pale by day and
 * deep at night, so the words read anywhere on it.
 */
class WidgetGlow internal constructor(val day: Bitmap, val night: Bitmap) {
    internal companion object {
        fun of(cover: Bitmap): WidgetGlow {
            // Blurred again once enlarged, so the launcher's own scaling shows no steps.
            val field = blur(blur(cover.scale(SMALL, SMALL), SMALL_RADIUS).scale(FIELD, FIELD), FIELD_RADIUS)
            val pixels = IntArray(FIELD * FIELD)
            field.getPixels(pixels, 0, FIELD, 0, 0, FIELD, FIELD)
            val labs = pixels.map(::oklab)
            val sorted = labs.map { it[0] }.sorted()
            val low = sorted[(sorted.size * EDGE).toInt()]
            val high = sorted[(sorted.size * (1 - EDGE)).toInt()]
            return WidgetGlow(
                toned(labs, low, high, DAY_LEAST, DAY_MOST),
                toned(labs, low, high, NIGHT_LEAST, NIGHT_MOST),
            )
        }

        /** The field's lightness from [low]..[high] moved into [least]..[most]; hue and chroma stay as sRGB allows. */
        private fun toned(labs: List<DoubleArray>, low: Double, high: Double, least: Double, most: Double): Bitmap {
            val range = maxOf(high - low, LEAST_RANGE)
            val middle = (low + high) / 2
            val pixels = IntArray(labs.size) { i ->
                val (l, a, b) = labs[i]
                val t = ((l - middle) / range + HALF).coerceIn(0.0, 1.0)
                fromOklab(least + (most - least) * t, a, b)
            }
            return Bitmap.createBitmap(pixels, FIELD, FIELD, Bitmap.Config.ARGB_8888)
        }

        /** Three box blurs each way, near enough a Gaussian; the edges repeat their last pixel. */
        private fun blur(source: Bitmap, radius: Int): Bitmap {
            val width = source.width
            val height = source.height
            val pixels = IntArray(width * height)
            source.getPixels(pixels, 0, width, 0, 0, width, height)
            repeat(PASSES) {
                box(pixels, width, height, radius, across = true)
                box(pixels, width, height, radius, across = false)
            }
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        }

        private fun box(pixels: IntArray, width: Int, height: Int, radius: Int, across: Boolean) {
            val lines = if (across) height else width
            val length = if (across) width else height
            val line = IntArray(length)
            val span = 2 * radius + 1
            for (l in 0 until lines) {
                for (i in 0 until length) line[i] = pixels[index(l, i, width, across)]
                val sums = IntArray(CHANNELS)
                for (k in -radius..radius) add(sums, line[k.coerceIn(0, length - 1)], 1)
                for (i in 0 until length) {
                    pixels[index(l, i, width, across)] =
                        OPAQUE or (sums[0] / span shl 16) or (sums[1] / span shl 8) or (sums[2] / span)
                    add(sums, line[(i + radius + 1).coerceAtMost(length - 1)], 1)
                    add(sums, line[(i - radius).coerceAtLeast(0)], -1)
                }
            }
        }

        private fun add(sums: IntArray, colour: Int, sign: Int) {
            sums[0] += sign * (colour shr 16 and 0xFF)
            sums[1] += sign * (colour shr 8 and 0xFF)
            sums[2] += sign * (colour and 0xFF)
        }

        private fun index(line: Int, i: Int, width: Int, across: Boolean) = if (across) {
            line * width + i
        } else {
            i * width +
                line
        }
    }
}

private const val SMALL = 24
private const val SMALL_RADIUS = 3
private const val FIELD = 96
private const val FIELD_RADIUS = 6
private const val PASSES = 3
private const val CHANNELS = 3
private const val OPAQUE = 0xFF000000.toInt()

/** A few of the field's darkest and lightest pixels are left out, so a speck does not set the range. */
private const val EDGE = 0.02

/** A flat cover keeps to the middle of the range rather than spreading a few levels across all of it. */
private const val LEAST_RANGE = 0.25
private const val HALF = 0.5

/**
 * Oklab lightness: by day about tones 84 to 97, where the dark quiet words keep 4.5:1, at night about 6 to 30,
 * where the light ones do (WidgetGlowTest).
 */
private const val DAY_LEAST = 0.87
private const val DAY_MOST = 0.975
private const val NIGHT_LEAST = 0.2
private const val NIGHT_MOST = 0.38
