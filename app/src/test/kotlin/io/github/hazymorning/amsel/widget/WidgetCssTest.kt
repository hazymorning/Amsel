package io.github.hazymorning.amsel.widget

import androidx.compose.ui.graphics.toArgb
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.widget.CssProblem.Kind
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
        )
        for (value in written) assertNull(value, cssColor(value))
    }

    @Test fun readsCornersInPxOrDp() {
        assertEquals(12f, cssLength("12px"))
        assertEquals(8.5f, cssLength(" 8.5DP "))
        assertEquals(0f, cssLength("0"))
        for (value in listOf("12", "-4px", "12 px", "1em", "50%", "px", "")) assertNull(value, cssLength(value))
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

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val GRAY = 0xFF808080.toInt()
        const val RED = 0xFFFF0000.toInt()
        const val BLUE = 0xFF0000FF.toInt()
    }
}
