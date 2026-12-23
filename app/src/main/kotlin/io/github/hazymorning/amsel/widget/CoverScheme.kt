package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.blue
import androidx.core.graphics.green
import androidx.core.graphics.red
import androidx.palette.graphics.Palette
import io.github.hazymorning.amsel.ui.theme.largest
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * As Android's media controls take their colours from a cover: hue and chroma are Oklab's, tone is CIE L* as in
 * Material.
 */
class CoverScheme internal constructor(hue: Double, private val chroma: Double) {
    private val a = cos(hue)
    private val b = sin(hue)

    fun accent(tone: Double): Int = tone(chroma, tone)

    fun neutral(tone: Double): Int = tone(chroma * NEUTRAL, tone)

    fun neutralVariant(tone: Double): Int = tone(chroma * NEUTRAL + VARIANT, tone)

    fun vivid(tone: Double): Int = tone(if (chroma < GREY) chroma else MOST_CHROMA, tone)

    private fun tone(chroma: Double, tone: Double): Int {
        val y = luminanceOf(tone)
        return at(chroma, y) ?: at(largest(chroma, CHROMA_STEPS) { at(it, y) != null }, y) ?: grey(y)
    }

    private fun at(chroma: Double, y: Double): Int? {
        fun rgb(lightness: Double) = linear(lightness, chroma * a, chroma * b)
        return rgb(largest(1.0, LIGHTNESS_STEPS) { luminance(rgb(it)) < y }).takeIf { it.isDisplayable }?.let(::argb)
    }

    internal companion object {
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

internal fun oklab(rgb: Int): DoubleArray {
    val r = linear(rgb.red)
    val g = linear(rgb.green)
    val b = linear(rgb.blue)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return doubleArrayOf(
        0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
    )
}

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

private fun argb(rgb: DoubleArray) = Color.rgb(encoded(rgb[0]), encoded(rgb[1]), encoded(rgb[2]))

internal fun fromOklab(lightness: Double, a: Double, b: Double): Int {
    fun rgb(share: Double) = linear(lightness, a * share, b * share)
    rgb(1.0).let { if (it.isDisplayable) return argb(it) }
    return argb(rgb(largest(1.0, CHROMA_STEPS) { rgb(it).isDisplayable }))
}

private val DoubleArray.isDisplayable: Boolean get() = all { it in -SLACK..1 + SLACK }

private fun grey(y: Double) = encoded(y).let { Color.rgb(it, it, it) }

private fun luminance(rgb: DoubleArray) = 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2]

private fun luminanceOf(tone: Double): Double {
    val f = (tone + 16) / 116
    return if (tone > 8) f * f * f else tone * 27 / 24389
}

private const val CAM_CHROMA = 371.0

private const val NEUTRAL = 1.0 / 8
private const val VARIANT = 4 / CAM_CHROMA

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

private const val GREY = 0.02
private const val MOST_CHROMA = 0.4
