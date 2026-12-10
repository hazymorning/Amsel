package io.github.hazymorning.amsel.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.ui.theme.ThemeMode

/** A colour a style sheet can set: one part's property. [WidgetInk] works out the others from these. */
internal enum class InkRole(val part: String, val property: String) {
    Ground(WIDGET, BACKGROUND),
    Words(WIDGET, COLOR),
    Quiet(".secondary", COLOR),
    Cell(".button", BACKGROUND),
    Glyph(".button", COLOR),
    Play(".play", BACKGROUND),
    OnPlay(".play", COLOR),
    Bird(BIRD, COLOR),
}

/** The parts a sheet can style, each with what it takes; custom properties (--name) go on any of them. */
internal val CssParts: Map<String, Set<String>> =
    (InkRole.entries.map { it.part to it.property } + (WIDGET to RADIUS) + (BIRD to DISPLAY))
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, properties) -> properties.toSet() } + (ROOT to emptySet())

/** Something in a style sheet left unread, and why; [what] as written. */
internal data class CssProblem(val line: Int, val kind: Kind, val what: String = "") {
    enum class Kind { Part, Property, Value, Unset, AtRule, Shape, Brace }
}

/** Amsel's theme and the widgets' style sheet: together they give Amsel's own colours in a widget. */
internal data class WidgetTheme(val mode: ThemeMode = ThemeMode.System, val css: WidgetCss = WidgetCss.None)

/**
 * The widgets' style sheet: a small part of CSS, read into Amsel's own colours in a widget ([InkRole]), its corners
 * and the resting blackbird. It is only read, never run: nothing in it is fetched, and anything else it holds is
 * left out and told in [problems].
 */
internal class WidgetCss private constructor(
    /** As written; empty for Amsel's own colours. */
    val text: String,
    private val day: Map<InkRole, Int>,
    private val night: Map<InkRole, Int>,
    /** In dp; null keeps the launcher's corners. */
    val radius: Float?,
    val showsBird: Boolean,
    /** By line. */
    val problems: List<CssProblem>,
) {
    /** ARGB; null where the sheet leaves [role] to Amsel. */
    fun color(role: InkRole, night: Boolean): Int? = (if (night) this.night else day)[role]

    companion object {
        /** Far beyond what a widget's sheet needs; a longer text is read up to here. */
        const val MAX_LENGTH = 10_000

        val None = WidgetCss("", emptyMap(), emptyMap(), radius = null, showsBird = true, problems = emptyList())

        /** Amsel's own colours, written as a sheet: the style page shows it until another is written. */
        val Amsel: String = """
            |.widget {
            |  background: ${hex(Day.Background)};
            |  color: ${hex(Day.Ink)};
            |}
            |.secondary {
            |  color: ${hex(Day.Secondary)};
            |}
            |@media (prefers-color-scheme: dark) {
            |  .widget {
            |    background: ${hex(Night.Background)};
            |    color: ${hex(Night.Ink)};
            |  }
            |  .secondary {
            |    color: ${hex(Night.Secondary)};
            |  }
            |}
            |
        """.trimMargin()

        /**
         * Reads as CSS does where it can: a declaration it cannot read is dropped while reading, so an earlier one
         * holds; one whose var() has no value once looked up leaves its property to Amsel.
         */
        fun parse(text: String): WidgetCss {
            val written = text.take(MAX_LENGTH)
            val reader = CssReader(written)
            val problems = reader.problems.toMutableSet()
            val read = reader.declarations.filter { it.readable(problems) }
            val day = CssCascade(read, CssScheme.Light, problems)
            val night = CssCascade(read, CssScheme.Dark, problems)
            val byDay = day.colors()
            val atNight = night.colors()
            val radius = day.shape(WIDGET, RADIUS, night, ::cssLength)
            val bird = day.shape(BIRD, DISPLAY, night, ::shown)
            // Last: reading the values above tells problems of their own.
            val told = problems.sortedBy { it.line }
            return WidgetCss(written, byDay, atNight, radius, showsBird = bird != false, told)
        }
    }
}

/** The declarations that hold by day or at night, later ones and !important ones winning, as in CSS. */
private class CssCascade(declarations: List<CssDeclaration>, scheme: CssScheme, val problems: MutableSet<CssProblem>) {
    private val held = HashMap<Pair<String, String>, CssDeclaration>()

    init {
        for (declaration in declarations) {
            if (declaration.scheme != CssScheme.Both && declaration.scheme != scheme) continue
            val key = declaration.selector to declaration.property
            val earlier = held[key]
            if (earlier == null || declaration.important || !earlier.important) held[key] = declaration
        }
    }

    fun colors(): Map<InkRole, Int> = buildMap {
        for (role in InkRole.entries) {
            val (value, line) = value(role.part, role.property) ?: continue
            val color = colorOf(role.property, value)
            if (color == null) problems += CssProblem(line, CssProblem.Kind.Value, value) else put(role, color)
        }
    }

    /** The corners or the bird: the same by day and at night, since a launcher's theme cannot change them. */
    fun <T : Any> shape(part: String, property: String, night: CssCascade, read: (String) -> T?): T? {
        val (value, line) = value(part, property) ?: return null
        val shape = read(value)
        if (shape == null) {
            problems += CssProblem(line, CssProblem.Kind.Value, value)
        } else if (night.value(part, property)?.first?.let(read) != shape) {
            problems += CssProblem(line, CssProblem.Kind.Shape)
        }
        return shape
    }

    /** [property]'s value on [part] with each var() replaced, and its line; null where it is left to Amsel. */
    fun value(part: String, property: String): Pair<String, Int>? {
        val declared = held[part to property] ?: return null
        val budget = Budget()
        val value = substituted(declared.value, part, budget)
        if (value == null) {
            problems += CssProblem(declared.line, CssProblem.Kind.Unset, budget.missing ?: declared.value)
            return null
        }
        return if (isCssWide(value)) null else value.ifBlank { declared.value } to declared.line
    }

    /** [value] with each var() replaced by its custom property, looked up from [part] to :root, or its fallback. */
    private fun substituted(value: String, part: String, budget: Budget): String? {
        var start = value.indexOf(VAR, ignoreCase = true)
        if (start < 0) return value
        val out = StringBuilder()
        var at = 0
        while (start >= 0) {
            val close = closingParenthesis(value, start + VAR.length - 1)
            if (close < 0 || !budget.spend()) return null
            val inside = value.substring(start + VAR.length, close)
            val comma = firstComma(inside)
            val name = (if (comma < 0) inside else inside.substring(0, comma)).trim()
            val replaced = custom(name, part)?.let { (holder, written) -> substituted(written, holder, budget) }
                ?: inside.takeIf { comma >= 0 }?.let { substituted(it.substring(comma + 1).trim(), part, budget) }
            if (replaced == null) {
                budget.missing = budget.missing ?: "var($name)"
                return null
            }
            out.append(value, at, start).append(replaced)
            if (out.length > MAX_VALUE) return null
            at = close + 1
            start = value.indexOf(VAR, at, ignoreCase = true)
        }
        return out.append(value, at, value.length).toString()
    }

    /** As custom properties inherit: from [part] itself, then the widget that holds it, then :root. */
    private fun custom(name: String, part: String): Pair<String, String>? {
        val chain = when (part) {
            ROOT -> listOf(ROOT)
            WIDGET -> listOf(WIDGET, ROOT)
            else -> listOf(part, WIDGET, ROOT)
        }
        for (holder in chain) held[holder to name]?.let { return holder to it.value }
        return null
    }
}

/** How many var() one value may replace: nesting cannot grow it exponentially, and a cycle ends. */
private class Budget(private var left: Int = MAX_SUBSTITUTIONS) {
    /** The first var() found without a value. */
    var missing: String? = null

    fun spend(): Boolean = left-- > 0
}

/** Whether CSS could read the declaration; if not it is told, and dropped as CSS drops it. */
private fun CssDeclaration.readable(problems: MutableSet<CssProblem>): Boolean {
    val takes = CssParts[selector].orEmpty()
    val problem = when {
        property.startsWith("--") -> null
        property !in takes -> CssProblem(line, CssProblem.Kind.Property, property)
        property in Shapes && scheme != CssScheme.Both -> CssProblem(line, CssProblem.Kind.Shape)
        value.isEmpty() -> CssProblem(line, CssProblem.Kind.Unset, property)
        value.contains(VAR, ignoreCase = true) || isCssWide(value) -> null
        !reads(property, value) -> CssProblem(line, CssProblem.Kind.Value, value)
        else -> null
    }
    problem?.let { problems += it }
    return problem == null
}

private fun reads(property: String, value: String): Boolean = when (property) {
    RADIUS -> cssLength(value) != null
    DISPLAY -> shown(value) != null
    else -> colorOf(property, value) != null
}

/** background: none, as in CSS, shows the wallpaper. */
private fun colorOf(property: String, value: String): Int? =
    if (property == BACKGROUND && value.trim().equals("none", ignoreCase = true)) TRANSPARENT else cssColor(value)

/** display: none hides the bird; the other values CSS gives the property show it. */
private fun shown(value: String): Boolean? = when (value.trim().lowercase()) {
    "none" -> false
    "block", "inline", "inline-block", "flex", "grid", "contents" -> true
    else -> null
}

/** CSS-wide keywords, which leave a property as it would be without the sheet: Amsel's. */
private fun isCssWide(value: String) = value.trim().lowercase() in CssWide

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

private fun hex(color: Color): String = "#" + Integer.toHexString(color.toArgb() and RGB).padStart(6, '0')

internal const val BACKGROUND = "background"
private const val COLOR = "color"
private const val RADIUS = "border-radius"
private const val DISPLAY = "display"
private const val ROOT = ":root"
private const val WIDGET = ".widget"
private const val BIRD = ".bird"
private const val VAR = "var("
private val Shapes = setOf(RADIUS, DISPLAY)
private val CssWide = setOf("initial", "inherit", "unset", "revert", "revert-layer")
private const val TRANSPARENT = 0
private const val RGB = 0xFFFFFF

/** Longer than any colour, with room for spaces. */
private const val MAX_VALUE = 256

/** Far more than a sheet's palette needs. */
private const val MAX_SUBSTITUTIONS = 64
