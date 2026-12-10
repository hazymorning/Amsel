package io.github.hazymorning.amsel.widget

import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** WCAG: 4.5:1 for words, 3:1 for a glyph and for a filled button against what lies around it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetInkTest {
    private val schemes = Covers.map { CoverScheme.of(WidgetSample.cover(it)) } + CoverScheme(hue = 0.0, chroma = 0.0)
    private val both = DayOrNight(ThemeMode.System, nightNow = false)

    private fun inks(style: WidgetStyle) = (schemes + null).map { WidgetInk.of(style, it, both) }

    private fun reads(what: String, ink: Int, on: Int, ratio: Double) {
        val contrast = ColorUtils.calculateContrast(ink, on)
        assertTrue("$what: ${Integer.toHexString(ink)} on ${Integer.toHexString(on)} is $contrast", contrast >= ratio)
    }

    @Test fun everyLooksWordsAndPlayReadOnItsGround() {
        for (style in WidgetStyle.entries.filter { it.coverColours }) {
            for (ink in inks(style)) {
                for (night in listOf(false, true)) {
                    val ground = ink.ground.at(night)
                    reads("$style words", ink.words.at(night), ground, WORDS)
                    reads("$style quiet", ink.quiet.at(night), ground, WORDS)
                    reads("$style on play", ink.onPlay.at(night), ink.play.at(night), WORDS)
                    reads("$style play", ink.play.at(night), ground, GLYPH)
                }
            }
        }
    }

    /**
     * Over Fade's toned cover the darkest pixel by day is black lifted, the lightest at night white dimmed: under
     * the colour's trace at the far corner every glyph keeps 3:1, a shaded cell's too; where the words start, 4.5:1.
     * Without the cover's colours Fade shows no cover.
     */
    @Test fun fadesWordsAndGlyphsReadOverAnyCover() {
        for (ink in schemes.map { WidgetInk.of(WidgetStyle.Fade, it, both) }) {
            for (night in listOf(false, true)) {
                val ground = ink.ground.at(night)
                val cover = if (night) WidgetFade.dim else WidgetFade.lift(ground)
                val over = { along: Float -> ColorUtils.compositeColors(withAlpha(ground, along), cover) }
                val far = over(1f)
                val shaded = ColorUtils.compositeColors(ink.cell.at(night), far)
                for ((what, colour) in listOf("words" to ink.words.at(night), "quiet" to ink.quiet.at(night))) {
                    reads("Fade $what glyph", colour, far, GLYPH)
                    reads("Fade $what glyph in a cell", colour, shaded, GLYPH)
                    reads("Fade $what", colour, over(WORDS_START), WORDS)
                }
            }
        }
    }

    @Test fun amselsOwnSheetDrawsAsNoSheet() {
        val amsels = WidgetCss.parse(WidgetCss.Amsel)
        for (style in WidgetStyle.entries.filter { it.coverColours }) {
            for (scheme in listOf(null, schemes.first())) {
                assertEquals("$style", WidgetInk.of(style, scheme, both), WidgetInk.of(style, scheme, both, amsels))
            }
        }
    }

    /** What the sheet leaves out follows from what it sets, as Amsel's own colours follow from its paper and ink. */
    @Test fun aSheetSetsAmselsOwnColoursAndTheRestFollows() {
        val sheet = WidgetCss.parse(".widget { background: #203040; color: #f0e8d8 }")
        val ink = WidgetInk.of(WidgetStyle.Colour, null, both, sheet)
        assertEquals(DayNightColor(INK_GROUND, INK_GROUND), ink.ground)
        assertEquals(DayNightColor(INK_WORDS, INK_WORDS), ink.words)
        assertEquals(DayNightColor(QUIET_WORDS, QUIET_WORDS), ink.quiet)
        assertEquals(ink.words, ink.glyph)
        assertEquals(ink.words, ink.play)
        assertEquals(ink.ground, ink.onPlay)
        assertEquals(ink.quiet, ink.bird)
        // The cover's colours stay the cover's.
        val cover = schemes.first()
        val covered = WidgetInk.of(WidgetStyle.Colour, cover, both, sheet)
        assertEquals(WidgetInk.of(WidgetStyle.Colour, cover, both), covered)
    }

    @Test fun dotsKeepTheCoversAccentOnTheSheetsPaper() {
        val sheet = WidgetCss.parse(".widget { background: #203040; color: #f0e8d8 }\n.play { background: red }")
        val scheme = schemes.first()
        val ink = WidgetInk.of(WidgetStyle.Dots, scheme, both, sheet)
        assertEquals(INK_GROUND, ink.ground.day)
        assertEquals(INK_WORDS, ink.words.night)
        assertEquals(WidgetInk.of(WidgetStyle.Dots, scheme, both).play, ink.play)
        assertEquals(RED, WidgetInk.of(WidgetStyle.Dots, null, both, sheet).play.day)
    }

    @Test fun theGlyphItWorksOutReadsOnTheSheetsPlayCell() {
        val sheet = WidgetCss.parse(".widget { background: #fffbe6; color: #3a2e00 }\n.play { background: #e0b000 }")
        val ink = WidgetInk.of(WidgetStyle.Colour, null, both, sheet)
        reads("on play", ink.onPlay.day, ink.play.day, GLYPH)
    }

    /** Without a sheet, Amsel's own colours as they always were: its ink shaded 12% by day and 18% at night. */
    @Test fun withoutASheetAmselsOwnColoursStayAsTheyWere() {
        val ink = WidgetInk.of(WidgetStyle.Colour, null, both)
        val ground = DayNightColor(Day.Background.toArgb(), Night.Background.toArgb())
        val words = DayNightColor(Day.Ink.toArgb(), Night.Ink.toArgb())
        assertEquals(ground, ink.ground)
        assertEquals(words, ink.words)
        assertEquals(DayNightColor(Day.Secondary.toArgb(), Night.Secondary.toArgb()), ink.quiet)
        assertEquals(words, ink.play)
        assertEquals(words.alpha(INK_PRESSED).over(ground), ink.playPressed)
        assertEquals(ground, ink.onPlay)
        assertEquals(words.alpha(DAY_CELL, NIGHT_CELL), ink.cell)
        assertEquals(words.alpha(DAY_PRESSED, NIGHT_PRESSED), ink.cellPressed)
        assertEquals(words.alpha(DAY_CELL, NIGHT_CELL), ink.barePressed)
    }

    /** Light or Dark, as Amsel's theme may fix them, look the same whether the launcher is light or dark. */
    @Test fun aThemeAmselFixesLooksTheSameEitherWay() {
        val sheet = WidgetCss.parse(
            ".widget { color: #203040 }\n@media (prefers-color-scheme: dark) { .play { color: red } }",
        )
        for (mode in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            val pick = DayOrNight(mode, nightNow = false)
            for (style in WidgetStyle.entries.filter { it.coverColours }) {
                for (scheme in listOf(null, schemes.first())) {
                    for (css in listOf(WidgetCss.None, sheet)) {
                        val ink = WidgetInk.of(style, scheme, pick, css)
                        val colours = with(ink) {
                            listOf(ground, words, quiet, play, playPressed, onPlay, cell, cellPressed, barePressed)
                        } + ink.glyph + ink.bird
                        for (colour in colours) assertEquals("$mode $style", colour.day, colour.night)
                    }
                }
            }
        }
    }

    @Test fun fadeTakesTheSheetsCellsUntilACoverLiesBehind() {
        val sheet = WidgetCss.parse(".button { background: red }")
        assertEquals(DayNightColor(RED, RED), WidgetInk.of(WidgetStyle.Fade, null, both, sheet).cell)
        val covered = WidgetInk.of(WidgetStyle.Fade, schemes.first(), both, sheet)
        assertEquals(covered.ground.alpha(PANE), covered.cell)
    }

    private fun withAlpha(colour: Int, along: Float) =
        ColorUtils.setAlphaComponent(colour, (WidgetFade.alpha(along) * 255).toInt())

    private companion object {
        val Covers = listOf("album_1", "album_3", "album_7", "album_11", "playlist_4", "podcast_2", "artist_3")
        const val WORDS = 4.5

        /** Fade's words start within this share of its diagonal. */
        const val WORDS_START = 0.4f
        const val GLYPH = 3.0
        const val INK_GROUND = 0xFF203040.toInt()
        const val INK_WORDS = 0xFFF0E8D8.toInt()

        /** The words at 64% of their opacity, as Amsel's secondary stands to its ink. */
        const val QUIET_WORDS = 0xA3F0E8D8.toInt()
        const val RED = 0xFFFF0000.toInt()

        /** Amsel's own shades of its ink, and Fade's pane of the ground over a cover. */
        const val DAY_CELL = 0.12f
        const val NIGHT_CELL = 0.18f
        const val DAY_PRESSED = 0.2f
        const val NIGHT_PRESSED = 0.28f
        const val INK_PRESSED = 0.84f
        const val PANE = 0.5f
    }
}
