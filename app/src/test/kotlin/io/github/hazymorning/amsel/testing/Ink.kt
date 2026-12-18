package io.github.hazymorning.amsel.testing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Whether two colours differ by more than rounding. */
fun Color.differs(other: Color): Boolean =
    abs(red - other.red) > TOLERANCE || abs(green - other.green) > TOLERANCE || abs(blue - other.blue) > TOLERANCE

/** The first row from [from] on that holds anything but [paper] in [columns], or -1. */
fun PixelMap.firstInk(paper: Color, from: Int = 0, columns: IntRange = 0 until width): Int =
    (from until height).firstOrNull { y -> columns.any { x -> this[x, y].differs(paper) } } ?: -1

/** The first and last of [rows] whose pixel at [x] is anything but [paper], or null where all are paper. */
fun PixelMap.inkSpan(x: Int, rows: IntRange, paper: Color): IntRange? {
    val inked = rows.filter { this[x, it].differs(paper) }
    return if (inked.isEmpty()) null else inked.first()..inked.last()
}

/** How much of a circle of [radius] round [centre], 0 to 1, is drawn in anything but [ground]. */
fun PixelMap.inkAround(centre: Offset, radius: Float, ground: Color, samples: Int = 720): Float {
    val inked = (0 until samples).count { i ->
        val angle = 2 * PI * i / samples
        val x = (centre.x + radius * cos(angle)).roundToInt()
        val y = (centre.y + radius * sin(angle)).roundToInt()
        this[x, y].differs(ground)
    }
    return inked / samples.toFloat()
}

/** The longest unbroken arc of a circle of [radius] round [centre] drawn in [ground] alone, in degrees. */
fun PixelMap.longestGap(centre: Offset, radius: Float, ground: Color, samples: Int = 3600): Float {
    val clear = BooleanArray(samples) { i ->
        val angle = 2 * PI * i / samples
        !this[(centre.x + radius * cos(angle)).roundToInt(), (centre.y + radius * sin(angle)).roundToInt()]
            .differs(ground)
    }
    if (clear.all { it }) return 360f
    val start = clear.indexOfFirst { !it }
    var longest = 0
    var run = 0
    for (k in 1..samples) {
        if (clear[(start + k) % samples]) {
            run++
            longest = maxOf(longest, run)
        } else {
            run = 0
        }
    }
    return longest * 360f / samples
}

/**
 * How wide a line of [ink] on [ground] is where the row through [from] crosses it within [length] pixels to the
 * right, in pixels: each pixel counts as far as it has turned from [ground] to [ink].
 */
fun PixelMap.lineAcross(from: Offset, length: Int, ground: Color, ink: Color): Float {
    val y = from.y.roundToInt()
    val start = from.x.roundToInt()
    return (start until start + length).sumOf { x ->
        val pixel = this[x, y]
        ((ground.grey - pixel.grey) / (ground.grey - ink.grey)).coerceIn(0f, 1f).toDouble()
    }.toFloat()
}

private val Color.grey get() = (red + green + blue) / 3f

/**
 * How far the ink in [box] has faded against the ink in [reference]: 0 as strong, 1 gone. Each is taken at its
 * strongest, against the paper at [box]'s corner.
 */
fun PixelMap.fade(box: Rect, reference: Rect): Float {
    val paper = this[box.left.toInt(), box.top.toInt()]
    fun strongest(r: Rect): Float = (r.left.toInt() until r.right.toInt()).maxOf { x ->
        (r.top.toInt() until minOf(r.bottom.toInt(), height)).maxOfOrNull { y ->
            val c = this[x, y]
            maxOf(abs(c.red - paper.red), abs(c.green - paper.green), abs(c.blue - paper.blue))
        } ?: 0f
    }
    return 1f - strongest(box) / strongest(reference)
}

/** Whether every pixel of [other] matches this one. */
fun PixelMap.sameAs(other: PixelMap): Boolean = width == other.width && height == other.height &&
    (0 until height).all { y -> (0 until width).all { x -> !this[x, y].differs(other[x, y]) } }

private const val TOLERANCE = 1.5f / 255f
