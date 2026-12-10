package io.github.hazymorning.amsel.widget

import androidx.compose.ui.graphics.toArgb
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.widget.CssProblem.Kind
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetCssTest {
    private fun parse(sheet: String) = WidgetCss.parse(sheet.trimIndent())

    private fun WidgetCss.day(role: InkRole) = color(role, night = false)

    private fun WidgetCss.night(role: InkRole) = color(role, night = true)

    @Test fun readsEachWayCssWritesAColour() {
        val written = mapOf(
            "#abc" to 0xFFAABBCC,
            "#ABCD" to 0xDDAABBCC,
            "#102030" to 0xFF102030,
            "#10203040" to 0x40102030,
            "rgb(16, 32, 48)" to 0xFF102030,
            "rgba(16,32,48,0.5)" to 0x80102030,
            "rgb(16 32 48 / 50%)" to 0x80102030,
            "rgb(100% 0% 0%)" to 0xFFFF0000,
            "hsl(120, 100%, 25%)" to 0xFF008000,
            "hsla(120deg 100% 25% / .5)" to 0x80008000,
            "hsl(0.5turn 100% 50%)" to 0xFF00FFFF,
            " RED " to 0xFFFF0000,
            "transparent" to 0,
        )
        for ((value, argb) in written) assertEquals(value, argb.toInt(), cssColor(value))
    }

    @Test fun leavesWhatIsNoColour() {
        val written = listOf(
            "", "#ab", "#abcde", "#ggg", "rgb(1, 2)", "rgb(1 2 3 4)", "rgb(1, 2, 3, 4, 5)", "rgb(1f, 2, 3)",
            "rgb(0x10, 2, 3)", "rgb(Infinity, 2, 3)", "rgb(1e99, 2, 3)", "hsl(1x 2% 3%)", "url(x)", "bluish", "12px",
            // Finite as written, beyond a float once turned into degrees.
            "hsl(1e38turn 100% 50%)", "hsl(3e37rad 100% 50%)",
        )
        for (value in written) assertNull(value, cssColor(value))
    }

    @Test fun readsCornersInPxOrDp() {
        assertEquals(12f, cssLength("12px"))
        assertEquals(8.5f, cssLength(" 8.5DP "))
        assertEquals(0f, cssLength("0"))
        for (value in listOf("12", "-4px", "12 px", "1em", "50%", "px", "")) assertNull(value, cssLength(value))
    }

    @Test fun mixesAsCssDoesInSrgb() {
        val mixed = mapOf(
            "color-mix(in srgb, red, blue)" to 0xFF800080,
            "color-mix(in srgb, red 25%, blue)" to 0xFF4000BF,
            "color-mix(in srgb, 25% red, blue)" to 0xFF4000BF,
            "color-mix(in srgb, red, blue 75%)" to 0xFF4000BF,
            "COLOR-MIX(IN SRGB, RED, BLUE)" to 0xFF800080,
            // Transparent fades the other without darkening it.
            "color-mix(in srgb, white 80%, transparent)" to 0xCCFFFFFF,
            "color-mix(in srgb,rgb(0 0 255 / 50%) 50%,transparent)" to 0x400000FF,
            // Short of 100% the mix is that much more transparent; beyond, the shares are scaled down.
            "color-mix(in srgb, red 30%, blue 30%)" to 0x99800080,
            "color-mix(in srgb, red 80%, blue 80%)" to 0xFF800080,
            "color-mix(in srgb, color-mix(in srgb, white, black) 50%, white)" to 0xFFC0C0C0,
        )
        for ((value, argb) in mixed) assertEquals(value, argb.toInt(), cssColor(value))
    }

    @Test fun leavesAMixCssCannotRead() {
        fun nested(depth: Int) = "color-mix(in srgb, ".repeat(depth) + "red" + ", blue)".repeat(depth)
        assertEquals(0xFF800080.toInt(), cssColor(nested(1)))
        assertTrue(cssColor(nested(8)) != null)
        val written = listOf(
            "color-mix(in oklab, red, blue)",
            "color-mix(srgb, red, blue)",
            "color-mix(red, blue)",
            "color-mix(in srgb, red)",
            "color-mix(in srgb, red, blue, green)",
            "color-mix(in srgb, red 0%, blue 0%)",
            "color-mix(in srgb, red 101%, blue)",
            "color-mix(in srgb, red -1%, blue)",
            "color-mix(in srgb, red 50, blue)",
            "color-mix(in srgb, red 50% 50%, blue)",
            "color-mix(in srgb, 50% 50%, blue)",
            "color-mix(in srgb, (red, blue)",
            "color-mix(in srgb, bluish, blue)",
            nested(9),
        )
        for (value in written) assertNull(value, cssColor(value))
    }

    @Test fun thePhonesColoursAreCustomPropertiesOnTheRoot() {
        val css = WidgetCss.parse(
            """
            .widget {
              background: color-mix(in srgb, var(--sys-surface-container-low) 80%, transparent);
              color: var(--sys-on-surface);
            }
            .secondary { color: var(--sys-unknown, gray) }
            """.trimIndent(),
            Phone,
        )
        assertEquals(0xCCF3F4F0.toInt(), css.day(InkRole.Ground))
        assertEquals(0xCC1B1C1B.toInt(), css.night(InkRole.Ground))
        assertEquals(0xFF1B1C1B.toInt(), css.day(InkRole.Words))
        assertEquals(0xFFE3E2E0.toInt(), css.night(InkRole.Words))
        assertEquals(GRAY, css.day(InkRole.Quiet))
        assertEquals(emptyList<CssProblem>(), css.problems)
    }

    @Test fun theSheetsOwnCustomPropertiesReplaceThePhones() {
        val onRoot = WidgetCss.parse(":root { --sys-on-surface: red }\n.widget { color: var(--sys-on-surface) }", Phone)
        assertEquals(RED, onRoot.day(InkRole.Words))
        assertEquals(RED, onRoot.night(InkRole.Words))
        val onPart = WidgetCss.parse(".play { --sys-on-surface: blue; color: var(--sys-on-surface) }", Phone)
        assertEquals(BLUE, onPart.day(InkRole.OnPlay))
        val without = WidgetCss.parse(".widget { color: var(--sys-on-surface) }")
        assertNull(without.day(InkRole.Words))
        assertEquals(listOf(CssProblem(1, Kind.Unset, "var(--sys-on-surface)")), without.problems)
    }

    @Test fun amselsOwnSheetHoldsAmselsColours() {
        val css = WidgetCss.parse(WidgetCss.Amsel)
        assertEquals(emptyList<CssProblem>(), css.problems)
        assertEquals(Day.Background.toArgb(), css.day(InkRole.Ground))
        assertEquals(Night.Ink.toArgb(), css.night(InkRole.Words))
        assertEquals(Night.Secondary.toArgb(), css.night(InkRole.Quiet))
    }

    @Test fun theNightTakesWhatTheDarkSchemeSets() {
        val css = parse(
            """
            .widget { background: white; color: black }
            @media (prefers-color-scheme: dark) { .widget { background: black } }
            @media (prefers-color-scheme: light) { .secondary { color: gray } }
            """,
        )
        assertEquals(WHITE, css.day(InkRole.Ground))
        assertEquals(BLACK, css.night(InkRole.Ground))
        assertEquals(BLACK, css.night(InkRole.Words))
        assertEquals(GRAY, css.day(InkRole.Quiet))
        assertNull(css.night(InkRole.Quiet))
        assertEquals(emptyList<CssProblem>(), css.problems)
    }

    @Test fun aLaterDeclarationWinsUnlessAnEarlierOneIsImportant() {
        val css = parse(".widget { color: red ! important; color: blue; background: red; background-color: blue }")
        assertEquals(RED, css.day(InkRole.Words))
        assertEquals(BLUE, css.day(InkRole.Ground))
    }

    @Test fun aDeclarationCssCannotReadLeavesTheOneBefore() {
        val css = parse(
            """
            .widget {
              color: red;
              color: bluish;
              background:;
            }
            """,
        )
        assertEquals(RED, css.day(InkRole.Words))
        assertEquals(listOf(CssProblem(3, Kind.Value, "bluish"), CssProblem(4, Kind.Unset, "background")), css.problems)
    }

    @Test fun cssWideKeywordsLeaveAPropertyToAmsel() {
        val css = parse(".widget { color: red; color: inherit; background: none }")
        assertNull(css.day(InkRole.Words))
        assertEquals(0, css.day(InkRole.Ground))
        assertEquals(emptyList<CssProblem>(), css.problems)
    }

    @Test fun customPropertiesComeFromThePartTheWidgetOrTheRoot() {
        val css = parse(
            """
            :root { --ink: #102030; --paper: white }
            .widget { --ink: #405060; color: var(--ink); background: var( --paper ) }
            .play { background: var(--ink); color: var(--none, var(--paper)) }
            .button { color: var(--missing) }
            """,
        )
        assertEquals(0xFF405060.toInt(), css.day(InkRole.Words))
        assertEquals(WHITE, css.day(InkRole.Ground))
        assertEquals(0xFF405060.toInt(), css.day(InkRole.Play))
        assertEquals(WHITE, css.day(InkRole.OnPlay))
        assertNull(css.day(InkRole.Glyph))
        assertEquals(listOf(CssProblem(4, Kind.Unset, "var(--missing)")), css.problems)
    }

    /** As in CSS, a custom property holds its value as worked out where it is set, and the part inherits that. */
    @Test fun aCustomPropertyIsWorkedOutWhereItIsSet() {
        val css = parse(
            """
            :root { --ink: var(--base); --base: red }
            .widget { --base: blue; color: var(--ink) }
            .play { --base: var(--base); background: var(--base, green) }
            """,
        )
        assertEquals(RED, css.day(InkRole.Words))
        // Its own --base names itself: a circle, so the fallback holds.
        assertEquals(GREEN, css.day(InkRole.Play))
        assertEquals(emptyList<CssProblem>(), css.problems)
    }

    @Test fun onACircleOrLeadingIntoOneACustomPropertyHasNoValue() {
        val css = parse(
            """
            :root { --a: var(--b, red); --b: var(--a); --c: var(--a, red) }
            .widget { color: var(--a, blue); background: var(--c, blue) }
            .play { background: var(--b) }
            """,
        )
        assertEquals(BLUE, css.day(InkRole.Words))
        assertEquals(BLUE, css.day(InkRole.Ground))
        assertNull(css.day(InkRole.Play))
        assertEquals(listOf(CssProblem(3, Kind.Unset, "var(--b)")), css.problems)
    }

    @Test fun customPropertiesGoThirtyTwoDeep() {
        fun chain(length: Int) =
            (1 until length).joinToString(" ") { "--d$it: var(--d${it + 1});" } + " --d$length: red;"
        assertEquals(RED, parse(":root { ${chain(32)} }\n.widget { color: var(--d1) }").day(InkRole.Words))
        val deeper = parse(":root { ${chain(33)} }\n.widget { color: var(--d1) }")
        assertNull(deeper.day(InkRole.Words))
        assertEquals(listOf(CssProblem(2, Kind.Unset, "var(--d1)")), deeper.problems)
    }

    @Test fun aVarCssCannotReadIsDroppedWhereItIsWritten() {
        fun nested(depth: Int) = "var(--x, ".repeat(depth) + "red" + ")".repeat(depth)
        val css = parse(
            """
            .widget {
              color: red;
              color: var(background);
              background: ${nested(8)};
              background: ${nested(9)};
              --: red;
            }
            .play { background: var(--x }
            """,
        )
        assertEquals(RED, css.day(InkRole.Words))
        assertEquals(RED, css.day(InkRole.Ground))
        val told = listOf(
            CssProblem(3, Kind.Value, "var(background)"),
            CssProblem(5, Kind.Value, nested(9)),
            CssProblem(6, Kind.Property, "--"),
            CssProblem(8, Kind.Value, "var(--x"),
        )
        assertEquals(told, css.problems)
    }

    @Test fun aValueGrownTooLongIsTold() {
        val css = parse(":root { --x: ${"#abc ".repeat(30)} }\n.widget { color: var(--x) var(--x) }")
        assertNull(css.day(InkRole.Words))
        assertEquals(listOf(CssProblem(2, Kind.Value, "var(--x) var(--x)")), css.problems)
    }

    @Test(timeout = 2_000)
    fun aCycleOrAnExplodingVarEndsAndIsTold() {
        val cycle = parse(":root { --a: var(--b); --b: var(--a) }\n.widget { color: var(--a) }")
        assertNull(cycle.day(InkRole.Words))
        assertEquals(Kind.Unset, cycle.problems.single().kind)
        // Each step doubles: unchecked, the last would stand for a billion words.
        val steps = (1..30).joinToString("\n") { "--v$it: var(--v${it - 1}) var(--v${it - 1});" }
        val laughs = parse(":root { --v0: red;\n$steps }\n.widget { color: var(--v30) }")
        assertNull(laughs.day(InkRole.Words))
        assertEquals(Kind.Unset, laughs.problems.single().kind)
    }

    @Test fun cornersAndTheBirdHoldByDayAndAtNight() {
        val css = parse(".widget { border-radius: 12px }\n.bird { display: none }")
        assertEquals(12f, css.radius)
        assertFalse(css.showsBird)
        val varying = parse(
            """
            :root { --r: 4px }
            .widget { border-radius: var(--r) }
            @media (prefers-color-scheme: dark) {
              :root { --r: 8px }
              .bird { display: none }
            }
            """,
        )
        assertEquals(4f, varying.radius)
        assertTrue(varying.showsBird)
        assertEquals(listOf(CssProblem(2, Kind.Shape), CssProblem(5, Kind.Shape)), varying.problems)
    }

    @Test fun tellsWhatItLeavesOutAndWhere() {
        val css = parse(
            """
            @import url(https://example.com/a.css);
            .title { color: red }
            .secondary { background: red; colour: red }
            @supports (color: red) { .widget { color: red } }
            .widget { color: red } }
            .bird { color red }
            """,
        )
        val told = listOf(
            CssProblem(1, Kind.AtRule),
            CssProblem(2, Kind.Part, ".title"),
            CssProblem(3, Kind.Property, "background"),
            CssProblem(3, Kind.Property, "colour"),
            CssProblem(4, Kind.AtRule),
            CssProblem(5, Kind.Brace),
            CssProblem(6, Kind.Property, "color red"),
        )
        assertEquals(told.toSet(), css.problems.toSet())
        assertEquals(RED, css.day(InkRole.Words))
    }

    @Test fun aSelectorIsToldOnItsOwnLine() {
        val css = parse(".widget,\n  .title,\n.play {\n  color: red\n}")
        assertEquals(listOf(CssProblem(2, Kind.Part, ".title")), css.problems)
        assertEquals(RED, css.day(InkRole.Words))
    }

    @Test fun sheetsThatDrawAlikeAreTold() {
        val red = parse(".widget { color: red }")
        assertTrue(red.drawsLike(parse(".widget { color: #f00 } /* the same red */")))
        assertTrue(red.drawsLike(parse(".widget { color: red }\n.title { color: blue }")))
        assertFalse(red.drawsLike(parse(".widget { color: blue }")))
        assertFalse(red.drawsLike(parse(".widget { color: red; border-radius: 0 }")))
        assertFalse(red.drawsLike(parse(".widget { color: red }\n.bird { display: none }")))
    }

    @Test fun commentsAndStringsOpenOrCloseNothing() {
        val css = parse(
            """
            /* } { */
            .widget { --note: "};{"; color: red } /* never closed
            .widget { color: blue }
            """,
        )
        assertEquals(RED, css.day(InkRole.Words))
        assertEquals(emptyList<CssProblem>(), css.problems)
    }

    @Test fun aValueIsQuotedAsWritten() {
        val css = parse(".widget { color: \"red\" }")
        assertEquals(listOf(CssProblem(1, Kind.Value, "\"red\"")), css.problems)
    }

    @Test(timeout = 2_000)
    fun anyTextReadsInTimeAndOnlyUpToItsLimit() {
        val long = ".widget { color: red }\n" + "{".repeat(WidgetCss.MAX_LENGTH)
        val css = WidgetCss.parse(long)
        assertEquals(WidgetCss.MAX_LENGTH, css.text.length)
        assertEquals(RED, css.day(InkRole.Words))
        for (junk in listOf("/*".repeat(5_000), "\"".repeat(10_000), ".widget,".repeat(1_000) + "{ color: red }")) {
            WidgetCss.parse(junk)
        }
    }

    /** Sheets as a hand might write them, numbers at the edges of a float: none may throw or tell a line it lacks. */
    @Test(timeout = 20_000)
    fun noSheetThrows() {
        val random = Random(SEED)
        repeat(FUZZED) {
            val sheet = random.sheet()
            val css = WidgetCss.parse(sheet, Phone)
            val lines = sheet.count { it == '\n' } + 1
            for (problem in css.problems) assertTrue(sheet, problem.line in 1..lines)
        }
    }

    /** Each as long as a sheet may be, and each as costly as its kind can make it. */
    @Test(timeout = 5_000)
    fun theCostliestSheetsReadInTime() {
        val many = WidgetCss.MAX_LENGTH / 16
        val fallbacks = "var(--y, ".repeat(8) + "red" + ")".repeat(8)
        fun root(each: (Int) -> String) = ":root { " + (1..many).joinToString(" ", transform = each) + " }\n"
        val sheets = listOf(
            // A chain of custom properties far deeper than they are followed.
            root { "--v$it: var(--v${it + 1});" } + ".widget { color: var(--v1) }",
            // Each twice the one before, until too long.
            root { "--v$it: var(--v${it - 1}) var(--v${it - 1});" } + ":root { --v0: #fff }\n" +
                ".widget { color: var(--v9) }",
            // Fallbacks as deep as they are read, over and over.
            root { "--x$it: $fallbacks;" } + ".widget { color: var(--x1) }",
            ".widget { color: " + "var(--none,)".repeat(many) + " }",
        )
        for (sheet in sheets) repeat(10) { WidgetCss.parse(sheet) }
    }

    private fun Random.sheet(): String = buildString {
        repeat(1 + nextInt(5)) {
            append(FuzzedParts.random(this@sheet))
            append(if (nextInt(8) == 0) " {\n" else " { ")
            repeat(1 + nextInt(4)) {
                append(FuzzedProperties.random(this@sheet)).append(": ").append(value(0))
                append(if (nextInt(6) == 0) " !important" else "")
                append(if (nextInt(4) == 0) ";\n" else "; ")
            }
            append(listOf("}", "}\n", "", "}}", "{").random(this@sheet))
        }
    }

    private fun Random.value(depth: Int): String = when (nextInt(if (depth > 2) 4 else 6)) {
        0 -> listOf("rgb", "rgba").random(this) + arguments("", "%")
        1 -> listOf("hsl", "hsla").random(this) + arguments("deg", "grad", "rad", "turn", "")
        2 -> "#" + List(nextInt(10)) { "0123456789abcdefg".random(this) }.joinToString("")
        3 -> number() + listOf("", "px", "dp", "%").random(this)
        4 -> "color-mix(" + FuzzedSpaces.random(this) + ", " + share(depth) + ", " + share(depth) + ")"
        else -> "var(--" + FuzzedNames.random(this) + (if (nextBoolean()) ", " + value(depth + 1) else "") + ")"
    }

    /** A colour in a mix, perhaps with a share before or after it. */
    private fun Random.share(depth: Int): String {
        val share = number() + "%"
        return when (nextInt(3)) {
            0 -> value(depth + 1)
            1 -> share + " " + value(depth + 1)
            else -> value(depth + 1) + " " + share
        }
    }

    /** Three arguments and perhaps an alpha, the first in one of [units], written either way CSS writes them. */
    private fun Random.arguments(vararg units: String): String {
        val first = number() + units.random(this)
        val rest = List(2 + nextInt(2)) { number() + listOf("", "%").random(this) }
        val alpha = rest.getOrNull(2)
        return if (nextBoolean()) {
            "(" + (listOf(first) + rest).joinToString(", ") + ")"
        } else {
            "($first ${rest[0]} ${rest[1]}" + (alpha?.let { " / $it" } ?: "") + ")"
        }
    }

    private fun Random.number(): String =
        listOf("0", "-1", ".5", "255", "1e38", "-3.4e38", "3e37", "1e-45", "1e39", "NaN").random(this)

    private companion object {
        const val SEED = 7L
        const val FUZZED = 4_000
        val Phone = SystemTokens(
            day = mapOf("--sys-surface-container-low" to "#f3f4f0", "--sys-on-surface" to "#1b1c1b"),
            night = mapOf("--sys-surface-container-low" to "#1b1c1b", "--sys-on-surface" to "#e3e2e0"),
        )
        val FuzzedParts = listOf(".widget", ".play", ".button", ":root", ".bird", ".title", ".widget, .play")
        val FuzzedProperties =
            listOf("background", "color", "border-radius", "display", "--a", "--b", "--sys-on-surface")
        val FuzzedNames = listOf("a", "b", "c", "sys-on-surface")
        val FuzzedSpaces = listOf("in srgb", "in oklab", "")
        const val GREEN = 0xFF008000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val GRAY = 0xFF808080.toInt()
        const val RED = 0xFFFF0000.toInt()
        const val BLUE = 0xFF0000FF.toInt()
    }
}
