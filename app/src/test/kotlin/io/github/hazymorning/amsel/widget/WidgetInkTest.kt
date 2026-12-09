package io.github.hazymorning.amsel.widget

import androidx.core.graphics.ColorUtils
import io.github.hazymorning.amsel.ui.theme.ThemeMode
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

    private fun withAlpha(colour: Int, along: Float) =
        ColorUtils.setAlphaComponent(colour, (WidgetFade.alpha(along) * 255).toInt())

    private companion object {
        val Covers = listOf("album_1", "album_3", "album_7", "album_11", "playlist_4", "podcast_2", "artist_3")
        const val WORDS = 4.5

        /** Fade's words start within this share of its diagonal. */
        const val WORDS_START = 0.4f
        const val GLYPH = 3.0
    }
}
