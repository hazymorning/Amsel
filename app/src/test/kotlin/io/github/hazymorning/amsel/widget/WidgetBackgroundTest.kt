package io.github.hazymorning.amsel.widget

import androidx.compose.ui.graphics.toArgb
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WidgetBackgroundTest {
    private val blue = CoverScheme(hue = -1.6, chroma = 0.12)

    private fun ground(style: WidgetStyle, theme: ThemeMode = ThemeMode.System, scheme: CoverScheme? = blue) =
        WidgetBackground.of(style, scheme, clearInk = false, theme, DayOrNight(theme, nightNow = false), WidgetCss.None)

    private fun ink(style: WidgetStyle, theme: ThemeMode = ThemeMode.System, scheme: CoverScheme? = blue) =
        checkNotNull(ground(style, theme, scheme).ink)

    @Test fun colourLiesOnTheCoversContainerByDayAndAtNight() {
        val paper = ink(WidgetStyle.Colour).ground
        assertEquals(blue.accent(90.0), paper.day)
        assertEquals(blue.accent(30.0), paper.night)
        assertEquals(WidgetColors.Cover, ground(WidgetStyle.Colour).colors)
    }

    @Test fun amselsLightThemeStaysLightAtNight() {
        val paper = ink(WidgetStyle.Colour, ThemeMode.Light).ground
        assertEquals(blue.accent(90.0), paper.day)
        assertEquals(paper.day, paper.night)
        assertEquals(WidgetColors.ClearInk, ground(WidgetStyle.Colour, ThemeMode.Light).colors)
    }

    @Test fun amselsDarkThemeStaysDarkByDay() {
        val paper = ink(WidgetStyle.Colour, ThemeMode.Dark).ground
        assertEquals(blue.accent(30.0), paper.day)
        assertEquals(paper.day, paper.night)
        assertEquals(WidgetColors.CoverDark, ground(WidgetStyle.Colour, ThemeMode.Dark).colors)
    }

    @Test fun withoutACoverTheLooksTakeAmselsPaper() {
        for (style in WidgetStyle.entries.filter { it.coverColours }) {
            val paper = ink(style, scheme = null).ground
            assertEquals(style.name, Day.background.toArgb(), paper.day)
            assertEquals(style.name, Night.background.toArgb(), paper.night)
        }
    }

    @Test fun dotsKeepAmselsPaperAndInkAndPlayTakesTheCoversColour() {
        val ink = ink(WidgetStyle.Dots)
        assertEquals(Day.background.toArgb(), ink.ground.day)
        assertEquals(Night.ink.toArgb(), ink.words.night)
        assertEquals(blue.vivid(56.0), ink.play.day)
        assertNotEquals(ink.words.day, ink.play.day)
    }

    @Test fun phoneAndClearKeepTheirOwnColours() {
        for (style in WidgetStyle.entries) assertEquals(style.name, style.coverColours, ground(style).ink != null)
        assertEquals(WidgetColors.Phone, ground(WidgetStyle.Phone).colors)
    }

    @Test fun earlierLooksKeepTheirPlace() {
        assertEquals(WidgetStyle.Colour, WidgetStyle.of("cover"))
        assertEquals(WidgetStyle.Fade, WidgetStyle.of("art"))
        assertEquals(WidgetStyle.Fade, WidgetStyle.of("tinted"))
        assertEquals(WidgetStyle.Glow, WidgetStyle.of("smoked"))
        assertEquals(WidgetStyle.Phone, WidgetStyle.of("plain"))
        assertEquals(WidgetStyle.Colour, WidgetStyle.of("frosted"))
        assertEquals(WidgetStyle.Colour, WidgetStyle.of(null))
    }
}
