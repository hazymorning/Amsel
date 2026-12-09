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

    /** The play cell, as the media controls' play button; [pressed] a tone deeper. */
    val play = tone(chroma, PLAY)
    val pressed = tone(chroma, PRESSED)

    /** The glyph on [play]. */
    val onPlay = tone(chroma * NEUTRAL, 10.0)
    val words = tone(chroma * NEUTRAL, 95.0)
    val quiet = tone(chroma * NEUTRAL + VARIANT, 80.0)

    /** Under light words, as the media controls' background. */
    val deep = tone(chroma, 30.0)

    /** [cover] in this scheme's tones alone, its darkest to its lightest, so light words read on all of it. */
    fun tinted(cover: Bitmap): Bitmap {
        val width = cover.width
        val height = cover.height
        val pixels = IntArray(width * height)
        cover.getPixels(pixels, 0, width, 0, 0, width, height)
        val counts = IntArray(LEVELS)
        for (pixel in pixels) counts[luma(pixel)]++
        // A few of the darkest and lightest pixels are left out, so a speck does not set the range.
        val dark = level(counts, (pixels.size * EDGE).toInt())
        val light = level(counts, (pixels.size * (1 - EDGE)).toInt())
        val middle = (dark + light) / 2.0
        val range = maxOf(light - dark, LEAST_RANGE).toDouble()
        val ramp = IntArray(LEVELS) { level ->
            val t = ((level - middle) / range + HALF).coerceIn(0.0, 1.0)
            tone(chroma * (SHADOW_CHROMA + (1 - SHADOW_CHROMA) * t), SHADOWS + (LIGHTS - SHADOWS) * t)
        }
        for (i in pixels.indices) pixels[i] = ramp[luma(pixels[i])]
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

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

private fun oklab(rgb: Int): DoubleArray {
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

private fun grey(y: Double) = encoded(y).let { OPAQUE or (it shl 16) or (it shl 8) or it }

private fun luminance(rgb: DoubleArray) = 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2]

/** Relative luminance from CIE L*. */
private fun luminanceOf(tone: Double): Double {
    val f = (tone + 16) / 116
    return if (tone > 8) f * f * f else tone * 27 / 24389
}

/** Rec. 709 luma of an sRGB pixel, 0 to 255. */
private fun luma(argb: Int) = (54 * (argb shr 16 and 0xFF) + 183 * (argb shr 8 and 0xFF) + 19 * (argb and 0xFF)) shr 8

/** The level below which [rank] pixels lie. */
private fun level(counts: IntArray, rank: Int): Int {
    var seen = 0
    for (level in counts.indices) {
        seen += counts[level]
        if (seen > rank) return level
    }
    return counts.size - 1
}

private const val OPAQUE = 0xFF000000.toInt()

/** Material's tones for the media controls' play button (accent 100) and, a step deeper, pressed. */
private const val PLAY = 90.0
private const val PRESSED = 80.0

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

/** A tinted cover's tones: at its lightest still deep enough that the quiet words keep 4.5:1. */
private const val SHADOWS = 6.0
private const val LIGHTS = 35.0
private const val SHADOW_CHROMA = 0.6
private const val LEVELS = 256
private const val EDGE = 0.02

/** A flat cover keeps to the middle tones rather than spreading a few levels across all of them. */
private const val LEAST_RANGE = 64
private const val HALF = 0.5
