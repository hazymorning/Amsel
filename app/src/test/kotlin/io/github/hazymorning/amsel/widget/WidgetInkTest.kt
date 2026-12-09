package io.github.hazymorning.amsel.widget

import android.graphics.Color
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

    @Test fun fadesButtonsReadOverAnyCover() {
        for (ink in inks(WidgetStyle.Fade)) {
            for (night in listOf(false, true)) {
                for (cover in listOf(Color.WHITE, Color.BLACK)) {
                    val cell = ColorUtils.compositeColors(ink.cell.at(night), cover)
                    reads("Fade glyph", ink.words.at(night), cell, GLYPH)
                }
            }
        }
    }

    private companion object {
        val Covers = listOf("album_1", "album_3", "album_7", "album_11", "playlist_4", "podcast_2", "artist_3")
        const val WORDS = 4.5
        const val GLYPH = 3.0
    }
}
