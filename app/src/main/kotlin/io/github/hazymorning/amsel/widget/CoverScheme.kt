package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import androidx.palette.graphics.Palette
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The colours Android's media controls take from a cover: Material's content scheme around the colour Material
 * would seed it with. Hue and chroma are Oklab's, tone is CIE L* as in Material, chroma lowered to fit sRGB.
 */
class CoverScheme internal constructor(hue: Double, private val chroma: Double) {
    private val a = cos(hue)
    private val b = sin(hue)

    /** At CIE L* [tone], with the cover's chroma: Android's play button at 90, its background at 30. */
    fun accent(tone: Double): Int = tone(chroma, tone)

    /** Nearly grey, for words: Material's neutral palette, an eighth of the cover's chroma. */
    fun neutral(tone: Double): Int = tone(chroma * NEUTRAL, tone)

    /** As [neutral] with a little more chroma, for quiet words: Material's neutral variant. */
    fun neutralVariant(tone: Double): Int = tone(chroma * NEUTRAL + VARIANT, tone)

    /** As colourful as sRGB holds at [tone], unless the cover is grey. */
    fun vivid(tone: Double): Int = tone(if (chroma < GREY) chroma else MOST_CHROMA, tone)

    /** This hue at [tone] with [chroma], or with as much of it as sRGB holds there. */
    private fun tone(chroma: Double, tone: Double): Int {
        val y = luminanceOf(tone)
        at(chroma, y)?.let { return it }
        var low = 0.0
        var high = chroma
        var best = grey(y)
        repeat(CHROMA_STEPS) {
            val mid = (low + high) / 2
            val found = at(mid, y)
            if (found == null) {
                high = mid
            } else {
                best = found
                low = mid
            }
        }
        return best
    }

    /** This hue with [chroma] at luminance [y], which rises with Oklab's lightness; null outside sRGB. */
    private fun at(chroma: Double, y: Double): Int? {
        var low = 0.0
        var high = 1.0
        repeat(LIGHTNESS_STEPS) {
            val mid = (low + high) / 2
            if (luminance(linear(mid, chroma * a, chroma * b)) < y) low = mid else high = mid
        }
        val rgb = linear((low + high) / 2, chroma * a, chroma * b)
        return if (rgb.all { it in -SLACK..1 + SLACK }) argb(rgb) else null
    }

    internal companion object {
        /** As SystemUI seeds its media controls: unfiltered, scored by the share of the cover near its hue and by chroma. */
        fun of(cover: Bitmap): CoverScheme {
            val swatches = Palette.from(cover).maximumColorCount(COLOURS).clearFilters().generate().swatches
            val total = swatches.sumOf { it.population }.toDouble()
            val colours = swatches.map { Seed(it.rgb, it.population / total) }
            val shares = DoubleArray(DEGREES)
            for (colour in colours) shares[colour.degree] += colour.share
            val seed = colours.maxByOrNull { colour ->
                val near = (-HUE_WINDOW..HUE_WINDOW).sumOf { shares[Math.floorMod(colour.degree + it, DEGREES)] }
                val chroma = colour.chroma * CAM_CHROMA
                SHARE_WEIGHT * near + (chroma - VIVID) * if (chroma < VIVID) DULL_WEIGHT else VIVID_WEIGHT
            }
            return CoverScheme(seed?.hue ?: 0.0, seed?.chroma ?: 0.0)
        }
    }
}

/** One of a cover's colours in Oklab's polar form, with its share of the cover. */
private class Seed(rgb: Int, val share: Double) {
    val hue: Double
    val chroma: Double
    val degree: Int

    init {
        val lab = oklab(rgb)
        hue = atan2(lab[2], lab[1])
        chroma = hypot(lab[1], lab[2])
        degree = Math.floorMod(Math.toDegrees(hue).roundToInt(), DEGREES)
    }
}

/** Oklab's lightness, a and b of an sRGB colour. */
internal fun oklab(rgb: Int): DoubleArray {
    val r = linear(rgb shr 16 and 0xFF)
    val g = linear(rgb shr 8 and 0xFF)
    val b = linear(rgb and 0xFF)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return doubleArrayOf(
        0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
    )
}

/** Linear sRGB from Oklab. */
private fun linear(lightness: Double, a: Double, b: Double): DoubleArray {
    val l = cube(lightness + 0.3963377774 * a + 0.2158037573 * b)
    val m = cube(lightness - 0.1055613458 * a - 0.0638541728 * b)
    val s = cube(lightness - 0.0894841775 * a - 1.2914855480 * b)
    return doubleArrayOf(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
    )
}

private fun cube(x: Double) = x * x * x

private fun linear(channel: Int): Double {
    val v = channel / 255.0
    return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
}

private fun encoded(linear: Double): Int {
    val v = linear.coerceIn(0.0, 1.0)
    return ((if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055) * 255).roundToInt()
}

private fun argb(rgb: DoubleArray) = OPAQUE or (encoded(rgb[0]) shl 16) or (encoded(rgb[1]) shl 8) or encoded(rgb[2])

/** The sRGB colour at Oklab's [lightness], [a] and [b], with as much of its chroma as sRGB holds there. */
internal fun fromOklab(lightness: Double, a: Double, b: Double): Int {
    var low = 0.0
    var high = 1.0
    if (linear(lightness, a, b).all { it in -SLACK..1 + SLACK }) return argb(linear(lightness, a, b))
    repeat(CHROMA_STEPS) {
        val mid = (low + high) / 2
        if (linear(lightness, a * mid, b * mid).all { it in -SLACK..1 + SLACK }) low = mid else high = mid
    }
    return argb(linear(lightness, a * low, b * low))
}

private fun grey(y: Double) = encoded(y).let { OPAQUE or (it shl 16) or (it shl 8) or it }

private fun luminance(rgb: DoubleArray) = 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2]

/** Relative luminance from CIE L*. */
private fun luminanceOf(tone: Double): Double {
    val f = (tone + 16) / 116
    return if (tone > 8) f * f * f else tone * 27 / 24389
}

private const val OPAQUE = 0xFF000000.toInt()

/** CAM16's chroma per Oklab's, the median over sRGB. */
private const val CAM_CHROMA = 371.0

/** Material's content scheme: the neutral palette at an eighth of the seed's chroma, its variant 4 more. */
private const val NEUTRAL = 1.0 / 8
private const val VARIANT = 4 / CAM_CHROMA

/** As SystemUI: 128 colours, the share within 15° of a hue, and chroma counted from 48. */
private const val COLOURS = 128
private const val DEGREES = 360
private const val HUE_WINDOW = 15
private const val SHARE_WEIGHT = 70.0
private const val VIVID = 48.0
private const val DULL_WEIGHT = 0.1
private const val VIVID_WEIGHT = 0.3

private const val LIGHTNESS_STEPS = 24
private const val CHROMA_STEPS = 16
private const val SLACK = 1e-4

/** Oklab's chroma below which a cover counts as grey, and more than sRGB holds at any tone. */
private const val GREY = 0.02
private const val MOST_CHROMA = 0.4
