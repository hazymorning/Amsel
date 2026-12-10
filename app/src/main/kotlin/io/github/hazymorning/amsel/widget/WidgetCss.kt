package io.github.hazymorning.amsel.widget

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

    /** Whether the widgets look the same with [other], however differently it is written. */
    fun drawsLike(other: WidgetCss): Boolean =
        day == other.day && night == other.night && radius == other.radius && showsBird == other.showsBird

    companion object {
        /** Far beyond what a widget's sheet needs; a longer text is read up to here. */
        const val MAX_LENGTH = 10_000

        val None = WidgetCss("", emptyMap(), emptyMap(), radius = null, showsBird = true, problems = emptyList())

        /** Amsel's own colours, written as a sheet: the style page shows it until another is written. */
        val Amsel: String = """
            |.widget {
            |  background: ${cssHex(Day.Background.toArgb())};
            |  color: ${cssHex(Day.Ink.toArgb())};
            |}
            |.secondary {
            |  color: ${cssHex(Day.Secondary.toArgb())};
            |}
            |@media (prefers-color-scheme: dark) {
            |  .widget {
            |    background: ${cssHex(Night.Background.toArgb())};
            |    color: ${cssHex(Night.Ink.toArgb())};
            |  }
            |  .secondary {
            |    color: ${cssHex(Night.Secondary.toArgb())};
            |  }
            |}
            |
        """.trimMargin()

        /**
         * Reads as CSS does where it can: a declaration it cannot read is dropped while reading, so an earlier one
         * holds; one whose var() has no value once looked up leaves its property to Amsel. The phone's [tokens] are
         * custom properties on :root, which the sheet's own replace.
         */
        fun parse(text: String, tokens: SystemTokens = SystemTokens.None): WidgetCss {
            val written = text.take(MAX_LENGTH)
            val reader = CssReader(written)
            val problems = reader.problems.toMutableSet()
            val read = reader.declarations.filter { it.readable(problems) }
            val day = CssCascade(read, CssScheme.Light, problems, tokens.day)
            val night = CssCascade(read, CssScheme.Dark, problems, tokens.night)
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

/**
 * Whether CSS could read the declaration; if not it is told, and dropped as CSS drops it. As in CSS, a custom
 * property may be empty, and a value with a var() is read only once the var() is replaced.
 */
private fun CssDeclaration.readable(problems: MutableSet<CssProblem>): Boolean {
    val custom = property.startsWith("--")
    val known = if (custom) isCustomName(property) else property in CssParts[selector].orEmpty()
    val problem = when {
        !known -> CssProblem(line, CssProblem.Kind.Property, property)
        property in Shapes && scheme != CssScheme.Both -> CssProblem(line, CssProblem.Kind.Shape)
        !custom && value.isEmpty() -> CssProblem(line, CssProblem.Kind.Unset, property)
        !varsRead(value) -> CssProblem(line, CssProblem.Kind.Value, value)
        custom || value.contains(VAR, ignoreCase = true) || isCssWide(value) || reads(property, value) -> null
        else -> CssProblem(line, CssProblem.Kind.Value, value)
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
internal fun colorOf(property: String, value: String): Int? =
    if (property == BACKGROUND && value.trim().equals("none", ignoreCase = true)) TRANSPARENT else cssColor(value)

/** display: none hides the bird; the other values CSS gives the property show it. */
private fun shown(value: String): Boolean? = when (value.trim().lowercase()) {
    "none" -> false
    "block", "inline", "inline-block", "flex", "grid", "contents" -> true
    else -> null
}

/** CSS-wide keywords, which leave a property as it would be without the sheet: Amsel's. */
internal fun isCssWide(value: String) = value.trim().lowercase() in CssWide

internal const val BACKGROUND = "background"
private const val COLOR = "color"
private const val RADIUS = "border-radius"
private const val DISPLAY = "display"
internal const val ROOT = ":root"
internal const val WIDGET = ".widget"
private const val BIRD = ".bird"
private val Shapes = setOf(RADIUS, DISPLAY)
private val CssWide = setOf("initial", "inherit", "unset", "revert", "revert-layer")
private const val TRANSPARENT = 0
