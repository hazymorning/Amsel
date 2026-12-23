package io.github.hazymorning.amsel.widget

import android.graphics.Color.BLACK
import android.graphics.Color.WHITE
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night

internal data class WidgetInk(
    val ground: DayNightColor,
    val words: DayNightColor,
    val quiet: DayNightColor,
    val play: DayNightColor,
    val playPressed: DayNightColor,
    val onPlay: DayNightColor,
    val cell: DayNightColor,
    val cellPressed: DayNightColor,
    val barePressed: DayNightColor,
    val glyph: DayNightColor = words,
    val bird: DayNightColor = quiet,
) {
    private fun onCover(): WidgetInk {
        val pane = ground.alpha(PANE)
        return copy(cell = pane, cellPressed = cellPressed.over(pane))
    }

    companion object {
        fun of(style: WidgetStyle, scheme: CoverScheme?, pick: DayOrNight, css: WidgetCss = WidgetCss.None): WidgetInk =
            when {
                scheme == null -> own(pick, css)
                style == WidgetStyle.Dots -> dots(scheme, pick, css)
                style == WidgetStyle.Fade -> cover(scheme, pick).onCover()
                else -> cover(scheme, pick)
            }

        private fun cover(scheme: CoverScheme, pick: DayOrNight): WidgetInk {
            val day = scheme.neutral(10.0)
            val night = scheme.neutral(95.0)
            val cell = pick(faded(day, DAY_CELL), faded(night, NIGHT_CELL))
            return WidgetInk(
                ground = pick(scheme.accent(90.0), scheme.accent(30.0)),
                words = pick(day, night),
                quiet = pick(scheme.neutralVariant(30.0), scheme.neutralVariant(80.0)),
                play = pick(scheme.accent(40.0), scheme.accent(90.0)),
                playPressed = pick(scheme.accent(30.0), scheme.accent(80.0)),
                onPlay = pick(scheme.neutral(99.0), scheme.neutral(10.0)),
                cell = cell,
                cellPressed = pick(faded(day, DAY_PRESSED), faded(night, NIGHT_PRESSED)),
                barePressed = cell,
            )
        }

        private fun dots(scheme: CoverScheme, pick: DayOrNight, css: WidgetCss): WidgetInk {
            val play = pick(scheme.vivid(DOTS_DAY_ACCENT), scheme.vivid(DOTS_NIGHT_ACCENT))
            val pressed = pick(scheme.vivid(DOTS_DAY_ACCENT - STEP), scheme.vivid(DOTS_NIGHT_ACCENT - STEP))
            val onPlay = pick(onAccent(play.day), onAccent(play.night))
            return own(pick, css).copy(play = play, playPressed = pressed, onPlay = onPlay)
        }

        private fun own(pick: DayOrNight, css: WidgetCss): WidgetInk {
            val day = OwnColors(css, night = false)
            val night = OwnColors(css, night = true)
            fun both(of: OwnColors.() -> Int) = pick(day.of(), night.of())
            return WidgetInk(
                ground = both { ground },
                words = both { words },
                quiet = both { quiet },
                play = both { play },
                playPressed = both { playPressed },
                onPlay = both { onPlay },
                cell = both { cell },
                cellPressed = both { cellPressed },
                barePressed = both { barePressed },
                glyph = both { glyph },
                bird = both { bird },
            )
        }

        private fun onAccent(accent: Int): Int {
            val ink = Day.ink.toArgb()
            val paper = Day.background.toArgb()
            val inkStandsOut = ColorUtils.calculateContrast(ink, accent) >= ColorUtils.calculateContrast(paper, accent)
            return if (inkStandsOut) ink else paper
        }
    }
}

/** One the style sheet leaves out follows from those it sets as Amsel's own follow from its paper and ink. */
internal class OwnColors(private val css: WidgetCss, private val night: Boolean) {
    val ground = sets(InkRole.Ground) ?: amsel(Day.background, Night.background)
    val words = sets(InkRole.Words) ?: amsel(Day.ink, Night.ink)

    val quiet = sets(InkRole.Quiet)
        ?: if (sets(InkRole.Words) == null) amsel(Day.secondary, Night.secondary) else faded(words, QUIET)
    val glyph = sets(InkRole.Glyph) ?: words
    val play = sets(InkRole.Play) ?: words
    val playPressed = ColorUtils.compositeColors(faded(play, INK_PRESSED), ground)
    val onPlay = sets(InkRole.OnPlay) ?: readableOn(play, ground)
    private val shade = if (night) NIGHT_CELL else DAY_CELL
    val cell = sets(InkRole.Cell) ?: faded(glyph, shade)
    val cellPressed = sets(InkRole.Cell)?.let { ColorUtils.compositeColors(faded(glyph, shade), it) }
        ?: faded(glyph, if (night) NIGHT_PRESSED else DAY_PRESSED)
    val barePressed = faded(glyph, shade)
    val bird = sets(InkRole.Bird) ?: quiet

    val darkInk: Boolean
        get() = ColorUtils.calculateLuminance(opaque(words)) < ColorUtils.calculateLuminance(opaque(ground))

    private fun sets(role: InkRole): Int? = css.color(role, night)

    private fun amsel(day: Color, atNight: Color): Int = (if (night) atNight else day).toArgb()

    private fun readableOn(play: Int, ground: Int): Int {
        val paper = opaque(ground)
        val cell = ColorUtils.compositeColors(play, paper)
        if (ColorUtils.calculateContrast(paper, cell) >= GLYPH_CONTRAST) return paper
        val black = ColorUtils.calculateContrast(BLACK, cell) >= ColorUtils.calculateContrast(WHITE, cell)
        return if (black) BLACK else WHITE
    }
}

private fun opaque(argb: Int) = argb or BLACK

private const val DAY_CELL = 0.12f
private const val NIGHT_CELL = 0.18f
private const val DAY_PRESSED = 0.2f
private const val NIGHT_PRESSED = 0.28f
private const val INK_PRESSED = 0.84f
private const val PANE = 0.5f

private const val QUIET = 0.64f

/** As for any glyph that must be seen (WCAG's 3:1). */
private const val GLYPH_CONTRAST = 3.0

/** Dots' accent: tones where Amsel's ink on it keeps 4.5:1 and it keeps 3:1 to the paper or the night. */
private const val DOTS_DAY_ACCENT = 56.0
private const val DOTS_NIGHT_ACCENT = 72.0
private const val STEP = 10.0
