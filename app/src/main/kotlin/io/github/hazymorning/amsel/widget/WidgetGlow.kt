package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.blue
import androidx.core.graphics.green
import androidx.core.graphics.red
import androidx.core.graphics.scale

internal object WidgetGlow {
    fun of(cover: Bitmap): DayNightBitmap {
        val field = blur(blur(cover.scale(SMALL, SMALL), SMALL_RADIUS).scale(FIELD, FIELD), FIELD_RADIUS)
        val labs = field.pixels().map(::oklab)
        val (low, high) = labs.map { it[0] }.withoutExtremes(EXTREMES)
        return DayNightBitmap(
            toned(labs, low, high, DAY_LEAST, DAY_MOST),
            toned(labs, low, high, NIGHT_LEAST, NIGHT_MOST),
        )
    }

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

    private fun blur(square: Bitmap, radius: Int): Bitmap {
        val side = square.width
        val pixels = square.pixels()
        repeat(PASSES) {
            for (row in 0 until side) average(pixels, start = row * side, step = 1, side, radius)
            for (column in 0 until side) average(pixels, start = column, step = side, side, radius)
        }
        return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
    }

    private fun average(pixels: IntArray, start: Int, step: Int, length: Int, radius: Int) {
        val line = IntArray(length) { pixels[start + it * step] }
        val span = 2 * radius + 1
        var red = 0
        var green = 0
        var blue = 0
        fun add(at: Int, times: Int) {
            val pixel = line[at.coerceIn(0, length - 1)]
            red += times * pixel.red
            green += times * pixel.green
            blue += times * pixel.blue
        }
        for (i in -radius..radius) add(i, 1)
        for (i in 0 until length) {
            pixels[start + i * step] = Color.rgb(red / span, green / span, blue / span)
            add(i + radius + 1, 1)
            add(i - radius, -1)
        }
    }
}

private const val SMALL = 24
private const val SMALL_RADIUS = 3
private const val FIELD = 96
private const val FIELD_RADIUS = 6
private const val PASSES = 3

private const val EXTREMES = 0.02

private const val LEAST_RANGE = 0.25
private const val HALF = 0.5

/** Tones where the quiet words keep 4.5:1. */
private const val DAY_LEAST = 0.87
private const val DAY_MOST = 0.975
private const val NIGHT_LEAST = 0.2
private const val NIGHT_MOST = 0.38
