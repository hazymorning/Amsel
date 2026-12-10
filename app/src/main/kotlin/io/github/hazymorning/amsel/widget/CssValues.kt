package io.github.hazymorning.amsel.widget

import kotlin.math.PI
import kotlin.math.roundToInt

/** A CSS colour as ARGB: #rgb, #rgba, #rrggbb, #rrggbbaa, rgb(), rgba(), hsl(), hsla(), color-mix() or a basic name. */
internal fun cssColor(value: String): Int? = color(value.trim().lowercase(), depth = 1)

/** #rrggbb, or #rrggbbaa where [argb] is see-through. */
internal fun cssHex(argb: Int): String {
    val rgb = Integer.toHexString(argb and RGB).padStart(RGB_DIGITS, '0')
    val alpha = argb ushr ALPHA
    return if (alpha == BYTE) "#$rgb" else "#$rgb" + Integer.toHexString(alpha).padStart(2, '0')
}

private fun color(written: String, depth: Int): Int? = when {
    written.startsWith('#') -> hexColor(written.substring(1))
    written.endsWith(')') -> functionColor(written, depth)
    else -> NamedColors[written]
}

/** A length in dp: 0, or a number of px (a CSS px is about a dp) or of dp; never negative. */
internal fun cssLength(value: String): Float? {
    val written = value.trim().lowercase()
    val length = when {
        written.endsWith("px") || written.endsWith("dp") -> cssNumber(written.dropLast(2))
        else -> cssNumber(written)?.takeIf { it == 0f }
    }
    return length?.takeIf { it >= 0f }
}

/** CSS's number grammar only: no hex, no infinity, no Kotlin suffixes such as 1f. */
internal fun cssNumber(written: String): Float? {
    var at = 0
    fun digits(): Int {
        val from = at
        while (at < written.length && written[at] in '0'..'9') at++
        return at - from
    }
    if (at < written.length && (written[at] == '+' || written[at] == '-')) at++
    var count = digits()
    if (at < written.length && written[at] == '.') {
        at++
        count += digits()
    }
    if (count == 0) return null
    if (at < written.length && (written[at] == 'e' || written[at] == 'E')) {
        at++
        if (at < written.length && (written[at] == '+' || written[at] == '-')) at++
        if (digits() == 0) return null
    }
    return if (at == written.length) written.toFloat().takeIf { it.isFinite() } else null
}

private fun hexColor(digits: String): Int? {
    if (digits.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
    val full = when (digits.length) {
        3, 4 -> buildString { digits.forEach { append(it).append(it) } }
        6, 8 -> digits
        else -> return null
    }
    val value = full.toLong(HEX)
    if (full.length == RGB_DIGITS) return (OPAQUE or value).toInt()
    // CSS writes the alpha last, Android first.
    return (((value and LAST_BYTE) shl ALPHA) or (value ushr 8)).toInt()
}

private fun functionColor(written: String, depth: Int): Int? {
    val open = written.indexOf('(')
    if (open < 0) return null
    val name = written.substring(0, open).trim()
    val inside = written.substring(open + 1, written.length - 1)
    if (name == "color-mix") return if (depth <= MAX_NESTING) mix(inside, depth) else null
    val parts = arguments(inside) ?: return null
    val alpha = if (parts.size == 4) share(parts[3], whole = 1f) ?: return null else 1f
    return when (name) {
        "rgb", "rgba" -> argb(
            alpha,
            channel(parts[0]) ?: return null,
            channel(parts[1]) ?: return null,
            channel(parts[2]) ?: return null,
        )

        "hsl", "hsla" -> hsl(
            hue(parts[0]) ?: return null,
            share(parts[1], whole = PERCENT) ?: return null,
            share(parts[2], whole = PERCENT) ?: return null,
            alpha,
        )

        else -> null
    }
}

/** "a, b, c[, d]" as CSS wrote colours first, or "a b c[ / d]" as it writes them now. */
private fun arguments(inside: String): List<String>? {
    if (',' in inside) return inside.split(',').map { it.trim() }.takeIf { parts -> parts.size in 3..4 }
    val halves = inside.split('/')
    if (halves.size > 2) return null
    val three = halves[0].split(*Spaces).filter { it.isNotEmpty() }
    val alpha = halves.getOrNull(1)?.trim()
    return if (three.size != 3 || alpha?.isEmpty() == true) null else three + listOfNotNull(alpha)
}

/** 0 to 255, or a percentage of it. */
private fun channel(written: String): Int? {
    val value = if (written.endsWith('%')) cssNumber(written.dropLast(1))?.times(BYTE / PERCENT) else cssNumber(written)
    return value?.coerceIn(0f, BYTE.toFloat())?.roundToInt()
}

/** A share from 0 to 1, as a percentage or a number up to [whole]. */
private fun share(written: String, whole: Float): Float? {
    val percent = written.endsWith('%')
    val value = if (percent) cssNumber(written.dropLast(1))?.div(PERCENT) else cssNumber(written)?.div(whole)
    return value?.coerceIn(0f, 1f)
}

/** In degrees, from deg, grad, rad, turn or a bare number. */
private fun hue(written: String): Float? {
    val degrees = when {
        written.endsWith("deg") -> cssNumber(written.dropLast(3))
        written.endsWith("grad") -> cssNumber(written.dropLast(4))?.times(TURN / GRADIANS)
        written.endsWith("rad") -> cssNumber(written.dropLast(3))?.times(TURN / (2 * PI.toFloat()))
        written.endsWith("turn") -> cssNumber(written.dropLast(4))?.times(TURN)
        else -> cssNumber(written)
    }
    // A finite number can overflow once turned into degrees: 1e38turn.
    return degrees?.takeIf { it.isFinite() }?.mod(TURN)
}

/** CSS Color 4's conversion: [hue] in degrees, [saturation] and [lightness] from 0 to 1. */
private fun hsl(hue: Float, saturation: Float, lightness: Float, alpha: Float): Int {
    val reach = saturation * minOf(lightness, 1 - lightness)
    fun channel(n: Int): Int {
        val k = (n + hue / HUE_STEP) % HUE_STEPS
        return ((lightness - reach * maxOf(-1f, minOf(k - 3, 9 - k, 1f))) * BYTE).roundToInt()
    }
    return argb(alpha, channel(0), channel(8), channel(4))
}

private fun argb(alpha: Float, red: Int, green: Int, blue: Int): Int =
    (alpha * BYTE).roundToInt() shl ALPHA or (red shl RED) or (green shl GREEN) or blue

/**
 * color-mix(in srgb, a [p%], b [q%]) as CSS Color 5 mixes: premultiplied, so a transparent colour fades the other
 * without darkening it, and shares that add up to less than 100% leave the mix that much more transparent.
 */
private fun mix(inside: String, depth: Int): Int? {
    val parts = topLevel(inside) { it == ',' } ?: return null
    if (parts.size != 3 || words(parts[0]) != listOf("in", "srgb")) return null
    val (first, firstShare) = mixed(parts[1], depth) ?: return null
    val (second, secondShare) = mixed(parts[2], depth) ?: return null
    val a = firstShare ?: secondShare?.let { PERCENT - it } ?: PERCENT / 2
    val b = secondShare ?: firstShare?.let { PERCENT - it } ?: PERCENT / 2
    val sum = a + b
    if (sum <= 0f) return null
    return blend(first, second, a / sum, keep = minOf(sum, PERCENT) / PERCENT)
}

/** A colour in a mix and its share in percent, written before or after it. */
private fun mixed(part: String, depth: Int): Pair<Int, Float?>? {
    val words = words(part) ?: return null
    val (written, share) = when (words.size) {
        1 -> words[0] to null
        2 -> if (words[0].endsWith('%')) words[1] to words[0] else words[0] to words[1]
        else -> return null
    }
    val color = color(written, depth + 1) ?: return null
    if (share == null) return color to null
    // CSS reads no share outside 0% to 100%.
    val percent = share.takeIf { it.endsWith('%') }?.let { cssNumber(it.dropLast(1)) }?.takeIf { it in 0f..PERCENT }
    return percent?.let { color to it }
}

/** [first] at [share] and [second] at the rest, then at [keep] of the opacity that gives. */
private fun blend(first: Int, second: Int, share: Float, keep: Float): Int {
    val firstAlpha = (first ushr ALPHA) / BYTE.toFloat() * share
    val secondAlpha = (second ushr ALPHA) / BYTE.toFloat() * (1 - share)
    val alpha = firstAlpha + secondAlpha
    fun channel(shift: Int): Int {
        if (alpha == 0f) return 0
        val premultiplied = (first ushr shift and BYTE) * firstAlpha + (second ushr shift and BYTE) * secondAlpha
        return (premultiplied / alpha).roundToInt().coerceIn(0, BYTE)
    }
    return argb(alpha * keep, channel(RED), channel(GREEN), channel(0))
}

/** [text] split by white space outside parentheses, empty parts left out. */
private fun words(text: String): List<String>? = topLevel(text) { it in Spaces }?.filter { it.isNotEmpty() }

/** [text] cut at each character [cut] takes outside parentheses; null where those do not pair. */
private fun topLevel(text: String, cut: (Char) -> Boolean): List<String>? {
    val parts = mutableListOf<String>()
    var depth = 0
    var start = 0
    for ((at, char) in text.withIndex()) {
        when {
            char == '(' -> depth++

            char == ')' -> if (--depth < 0) return null

            depth == 0 && cut(char) -> {
                parts += text.substring(start, at)
                start = at + 1
            }
        }
    }
    if (depth != 0) return null
    return parts + text.substring(start)
}

/** A var() as written in a value: where it starts and ends, the custom property it names, and its fallback. */
internal class VarCall(val start: Int, val end: Int, val name: String, val fallback: String?)

/** Each var() in [value], those in fallbacks left in theirs; null where one is not written as CSS writes it. */
internal fun varCalls(value: String): List<VarCall>? {
    val calls = mutableListOf<VarCall>()
    var start = value.indexOf(VAR, ignoreCase = true)
    while (start >= 0) {
        val close = closingParenthesis(value, start + VAR.length - 1)
        if (close < 0) return null
        val inside = value.substring(start + VAR.length, close)
        val comma = firstComma(inside)
        val name = (if (comma < 0) inside else inside.substring(0, comma)).trim()
        if (!isCustomName(name)) return null
        calls += VarCall(start, close + 1, name, if (comma < 0) null else inside.substring(comma + 1).trim())
        start = value.indexOf(VAR, close + 1, ignoreCase = true)
    }
    return calls
}

/** Whether each var() in [value] is written as CSS writes it, nested at most [MAX_NESTING] deep in fallbacks. */
internal fun varsRead(value: String, depth: Int = 1): Boolean {
    val calls = varCalls(value) ?: return false
    if (calls.isEmpty()) return true
    return depth <= MAX_NESTING && calls.all { call -> call.fallback?.let { varsRead(it, depth + 1) } ?: true }
}

/** --name, as CSS writes a custom property: letters, digits, - and _, or any beyond ASCII; -- alone is reserved. */
internal fun isCustomName(name: String): Boolean = name.length > 2 && name.startsWith("--") && name.all {
    it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' || it.code > ASCII
}

private fun closingParenthesis(value: String, open: Int): Int {
    var depth = 0
    for (at in open until value.length) {
        when (value[at]) {
            '(' -> depth++
            ')' -> if (--depth == 0) return at
        }
    }
    return -1
}

private fun firstComma(inside: String): Int {
    var depth = 0
    for ((at, char) in inside.withIndex()) {
        when (char) {
            '(' -> depth++
            ')' -> depth--
            ',' -> if (depth == 0) return at
        }
    }
    return -1
}

private val NamedColors: Map<String, Int> = mapOf(
    "black" to 0x000000,
    "silver" to 0xC0C0C0,
    "gray" to 0x808080,
    "grey" to 0x808080,
    "white" to 0xFFFFFF,
    "maroon" to 0x800000,
    "red" to 0xFF0000,
    "purple" to 0x800080,
    "fuchsia" to 0xFF00FF,
    "magenta" to 0xFF00FF,
    "green" to 0x008000,
    "lime" to 0x00FF00,
    "olive" to 0x808000,
    "yellow" to 0xFFFF00,
    "orange" to 0xFFA500,
    "navy" to 0x000080,
    "blue" to 0x0000FF,
    "teal" to 0x008080,
    "aqua" to 0x00FFFF,
    "cyan" to 0x00FFFF,
).mapValues { (_, rgb) -> (OPAQUE or rgb.toLong()).toInt() } + ("transparent" to 0)

private val Spaces = charArrayOf(' ', '\t', '\n', '\r', '\u000c')

private const val HEX = 16
private const val RGB_DIGITS = 6
private const val OPAQUE = 0xFF000000L
private const val LAST_BYTE = 0xFFL
private const val RGB = 0xFFFFFF
private const val BYTE = 0xFF
private const val ALPHA = 24
private const val RED = 16
private const val GREEN = 8
private const val PERCENT = 100f
private const val TURN = 360f
private const val GRADIANS = 400f
private const val HUE_STEP = 30f
private const val HUE_STEPS = 12f
internal const val VAR = "var("
private const val ASCII = 0x7F

/** Far deeper than a fallback or a mix needs; it bounds the work of reading one. */
private const val MAX_NESTING = 8
