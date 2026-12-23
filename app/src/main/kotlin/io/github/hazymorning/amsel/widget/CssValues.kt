package io.github.hazymorning.amsel.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.alpha
import androidx.core.graphics.blue
import androidx.core.graphics.green
import androidx.core.graphics.red
import kotlin.math.PI
import kotlin.math.roundToInt

internal fun cssColor(value: String): Int? = color(value.trim().lowercase(), depth = 1)

internal fun cssHex(argb: Int): String {
    fun hex(value: Int, digits: Int) = Integer.toHexString(value).padStart(digits, '0')
    val rgb = "#" + hex(argb and RGB, RGB_DIGITS)
    return if (argb.alpha == BYTE) rgb else rgb + hex(argb.alpha, 2)
}

private fun color(written: String, depth: Int): Int? = when {
    written.startsWith('#') -> hexColor(written.substring(1))
    written.endsWith(')') -> functionColor(written, depth)
    else -> NamedColors[written]
}

internal fun cssLength(value: String): Float? {
    val written = value.trim().lowercase()
    val length = when {
        written.endsWith("px") || written.endsWith("dp") -> cssNumber(written.dropLast(2))
        else -> cssNumber(written)?.takeIf { it == 0f }
    }
    return length?.takeIf { it >= 0f }
}

internal fun cssNumber(written: String): Float? =
    if (Number.matches(written)) written.toFloat().takeIf { it.isFinite() } else null

private fun hexColor(digits: String): Int? {
    if (digits.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
    val rgba = when (digits.length) {
        3, 4 -> buildString { digits.forEach { append(it).append(it) } }
        6, 8 -> digits
        else -> return null
    }
    return (rgba.drop(RGB_DIGITS).ifEmpty { "ff" } + rgba.take(RGB_DIGITS)).toLong(HEX).toInt()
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

        "hsl", "hsla" -> Color.hsl(
            hue(parts[0]) ?: return null,
            share(parts[1], whole = PERCENT) ?: return null,
            share(parts[2], whole = PERCENT) ?: return null,
            alpha,
        ).toArgb()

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

private fun channel(written: String): Int? {
    val value = if (written.endsWith('%')) cssNumber(written.dropLast(1))?.times(BYTE / PERCENT) else cssNumber(written)
    return value?.coerceIn(0f, BYTE.toFloat())?.roundToInt()
}

private fun share(written: String, whole: Float): Float? {
    val percent = written.endsWith('%')
    val value = if (percent) cssNumber(written.dropLast(1))?.div(PERCENT) else cssNumber(written)?.div(whole)
    return value?.coerceIn(0f, 1f)
}

private fun hue(written: String): Float? {
    val degrees = when {
        written.endsWith("deg") -> cssNumber(written.dropLast(3))
        written.endsWith("grad") -> cssNumber(written.dropLast(4))?.times(TURN / GRADIANS)
        written.endsWith("rad") -> cssNumber(written.dropLast(3))?.times(TURN / (2 * PI.toFloat()))
        written.endsWith("turn") -> cssNumber(written.dropLast(4))?.times(TURN)
        else -> cssNumber(written)
    }
    return degrees?.takeIf { it.isFinite() }?.mod(TURN)
}

private fun argb(alpha: Float, red: Int, green: Int, blue: Int): Int =
    (alpha * BYTE).roundToInt() shl 24 or (red shl 16) or (green shl 8) or blue

/**
 * color-mix(in srgb, a [p%], b [q%]) as CSS Color 5 mixes: premultiplied, and shares that add up to less than 100%
 * leave the mix that much more transparent.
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

private fun blend(first: Int, second: Int, share: Float, keep: Float): Int {
    val firstAlpha = first.alpha / BYTE.toFloat() * share
    val secondAlpha = second.alpha / BYTE.toFloat() * (1 - share)
    val alpha = firstAlpha + secondAlpha
    fun channel(first: Int, second: Int): Int {
        if (alpha == 0f) return 0
        return ((first * firstAlpha + second * secondAlpha) / alpha).roundToInt().coerceIn(0, BYTE)
    }
    return argb(
        alpha * keep,
        channel(first.red, second.red),
        channel(first.green, second.green),
        channel(first.blue, second.blue),
    )
}

private fun words(text: String): List<String>? = topLevel(text) { it in Spaces }?.filter { it.isNotEmpty() }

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

internal class VarCall(val start: Int, val end: Int, val name: String, val fallback: String?)

internal fun varCalls(value: String): List<VarCall>? {
    val calls = mutableListOf<VarCall>()
    var start = value.indexOf(VAR, ignoreCase = true)
    while (start >= 0) {
        val close = closingBracket(value, start + VAR.length - 1) ?: return null
        val inside = value.substring(start + VAR.length, close)
        val name = topLevel(inside) { it == ',' }?.first() ?: return null
        if (!isCustomName(name.trim())) return null
        val fallback = if (name.length < inside.length) inside.substring(name.length + 1).trim() else null
        calls += VarCall(start, close + 1, name.trim(), fallback)
        start = value.indexOf(VAR, close + 1, ignoreCase = true)
    }
    return calls
}

internal fun varsRead(value: String, depth: Int = 1): Boolean {
    val calls = varCalls(value) ?: return false
    if (calls.isEmpty()) return true
    return depth <= MAX_NESTING && calls.all { call -> call.fallback?.let { varsRead(it, depth + 1) } ?: true }
}

internal fun isCustomName(name: String): Boolean = name.length > 2 && name.startsWith("--") && name.all {
    it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' || it.code > ASCII
}

/** Null where it stays open. */
internal fun closingBracket(text: String, open: Int, end: Int = text.length): Int? {
    val opens = text[open]
    val closes = if (opens == '(') ')' else '}'
    var depth = 0
    for (at in open until end) {
        when (text[at]) {
            opens -> depth++
            closes -> if (--depth == 0) return at
        }
    }
    return null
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
).mapValues { (_, rgb) -> rgb or OPAQUE } + ("transparent" to 0)

private val Number = Regex("[+-]?([0-9]+(\\.[0-9]*)?|\\.[0-9]+)(e[+-]?[0-9]+)?", RegexOption.IGNORE_CASE)

private val Spaces = charArrayOf(' ', '\t', '\n', '\r', '\u000c')

private const val HEX = 16
private const val RGB_DIGITS = 6
private const val OPAQUE = 0xFF000000.toInt()
private const val RGB = 0xFFFFFF
private const val BYTE = 0xFF
private const val PERCENT = 100f
private const val TURN = 360f
private const val GRADIANS = 400f
internal const val VAR = "var("
private const val ASCII = 0x7F

private const val MAX_NESTING = 8
