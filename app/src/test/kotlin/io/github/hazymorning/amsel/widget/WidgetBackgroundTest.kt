package io.github.hazymorning.amsel.widget

import androidx.compose.ui.graphics.toArgb
import io.github.hazymorning.amsel.ui.theme.CoverColors
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WidgetBackgroundTest {
    private val orange = CoverColors(hue = 28f, saturation = 0.7f)

    private fun cover(hue: CoverColors?, theme: ThemeMode = ThemeMode.System) =
        WidgetBackground.of(WidgetStyle.Cover, hue, clearInk = false, theme)

    @Test fun coverTakesNowPlayingsPaper() {
        val paper = checkNotNull(cover(orange).paper)
        assertEquals(orange.tint(Day.Background, night = false).toArgb(), paper.day)
        assertEquals(orange.tint(Night.Background, night = true).toArgb(), paper.night)
        assertEquals(WidgetColors.Light, cover(orange).tone)
    }

    @Test fun aGreyCoverLeavesThePaperPlain() {
        val paper = checkNotNull(cover(null).paper)
        assertEquals(Day.Background.toArgb(), paper.day)
        assertEquals(Night.Background.toArgb(), paper.night)
    }

    @Test fun amselsLightThemeStaysLightAtNight() {
        val ground = cover(orange, ThemeMode.Light)
        val paper = checkNotNull(ground.paper)
        assertEquals(paper.day, paper.night)
        assertEquals(orange.tint(Day.Background, night = false).toArgb(), paper.day)
        assertEquals(WidgetColors.ClearInk, ground.tone)
    }

    @Test fun amselsDarkThemeStaysDarkByDay() {
        val ground = cover(orange, ThemeMode.Dark)
        val paper = checkNotNull(ground.paper)
        assertEquals(orange.tint(Night.Background, night = true).toArgb(), paper.day)
        assertEquals(paper.day, paper.night)
        assertEquals(WidgetColors.Dark, ground.tone)
    }

    @Test fun plainAndClearTakeNoPaper() {
        assertNull(WidgetBackground.of(WidgetStyle.Plain, orange, clearInk = false, ThemeMode.System).paper)
        assertNull(WidgetBackground.of(WidgetStyle.Clear, orange, clearInk = true, ThemeMode.System).paper)
    }

    @Test fun artTakesTheCoversDeepColourByDayAndAtNight() {
        val ground = WidgetBackground.of(
            WidgetStyle.Art,
            null,
            clearInk = false,
            ThemeMode.System,
            colour = 0xFF203040.toInt(),
        )
        val paper = checkNotNull(ground.paper)
        assertEquals(0xFF203040.toInt(), paper.day)
        assertEquals(paper.day, paper.night)
        assertEquals(WidgetColors.Dark, ground.tone)
    }

    @Test fun glassIsDarkUnderLightTextAndLightUnderInk() {
        val smoked = WidgetBackground.of(WidgetStyle.Smoked, orange, clearInk = true, ThemeMode.System)
        val frosted = WidgetBackground.of(WidgetStyle.Frosted, orange, clearInk = false, ThemeMode.System)
        assertEquals(WidgetColors.Dark, smoked.tone)
        assertEquals(WidgetColors.ClearInk, frosted.tone)
        assertNull(smoked.paper)
        assertNull(frosted.paper)
    }

    @Test fun aDarkenedWidgetTakesCover() = assertEquals(WidgetStyle.Cover, WidgetStyle.of("darkened"))
}
