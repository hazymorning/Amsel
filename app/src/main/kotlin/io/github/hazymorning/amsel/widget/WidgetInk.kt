package io.github.hazymorning.amsel.widget

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlin.math.roundToInt

/** A colour by day and at night, as ARGB: from Android 12 the launcher shows the one its theme asks for. */
internal data class DayNightColor(val day: Int, val night: Int) {
    /** At [day] and [night] of its own opacity. */
    fun alpha(day: Float, night: Float = day) = DayNightColor(faded(this.day, day), faded(this.night, night))

    fun at(night: Boolean): Int = if (night) this.night else day

    fun over(ground: DayNightColor) =
        DayNightColor(ColorUtils.compositeColors(day, ground.day), ColorUtils.compositeColors(night, ground.night))
}

/** The colours of a look, each by day and at night: the cover's, or Amsel's own as the style sheet sets them. */
internal data class WidgetInk(
    val ground: DayNightColor,
    val words: DayNightColor,
    val quiet: DayNightColor,
    /** The play cell, a step deeper while pressed, and its glyph. */
    val play: DayNightColor,
    val playPressed: DayNightColor,
    val onPlay: DayNightColor,
    /** A shaded cell, and while pressed; a bare cell is clear until pressed. */
    val cell: DayNightColor,
    val cellPressed: DayNightColor,
    val barePressed: DayNightColor,
    /** The other buttons' glyphs. */
    val glyph: DayNightColor = words,
    /** The resting blackbird. */
    val bird: DayNightColor = quiet,
) {
    /** Over Fade's cover a shaded cell is a pane of the ground, so its glyph reads however dark the cover. */
    private fun onCover(): WidgetInk {
        val pane = ground.alpha(PANE)
        return copy(cell = pane, cellPressed = cellPressed.over(pane))
    }

    companion object {
        /** Without a cover, Amsel's own colours as [css] sets them. */
        fun of(style: WidgetStyle, scheme: CoverScheme?, pick: DayOrNight, css: WidgetCss = WidgetCss.None): WidgetInk {
            val ink = when {
                scheme == null -> own(pick, css)
                style == WidgetStyle.Dots -> dots(scheme, pick, css)
                else -> cover(scheme, pick)
            }
            return if (style == WidgetStyle.Fade && scheme != null) ink.onCover() else ink
        }

        /** Material's content scheme: a container in the cover's colour, as Android's media controls lie on. */
        private fun cover(scheme: CoverScheme, pick: DayOrNight): WidgetInk {
            val day = scheme.neutral(10.0)
            val night = scheme.neutral(95.0)
            // Shaded by day or at night before the theme picks, so a theme Amsel fixes looks the same either way.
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

        /** One ink on Amsel's paper or night, the cover's most vivid colour the one accent. */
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

        /** Amsel's ink or paper on the accent, whichever stands out more. */
        private fun onAccent(accent: Int): Int {
            val ink = Day.Ink.toArgb()
            val paper = Day.Background.toArgb()
            val inkStandsOut = ColorUtils.calculateContrast(ink, accent) >= ColorUtils.calculateContrast(paper, accent)
            return if (inkStandsOut) ink else paper
        }
    }
}

/**
 * Amsel's own colours by day or at night, each as the style sheet sets it. One it leaves out follows from those it
 * sets as Amsel's own follow from its paper and ink, so without a sheet these are exactly Amsel's.
 */
internal class OwnColors(private val css: WidgetCss, private val night: Boolean) {
    val ground = sets(InkRole.Ground) ?: amsel(Day.Background, Night.Background)
    val words = sets(InkRole.Words) ?: amsel(Day.Ink, Night.Ink)

    /** Amsel's secondary beside Amsel's ink; beside the sheet's, its words softened as Amsel's secondary is. */
    val quiet = sets(InkRole.Quiet)
        ?: if (sets(InkRole.Words) == null) amsel(Day.Secondary, Night.Secondary) else faded(words, QUIET)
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

    /** The ink darker than the paper, as Amsel's by day: Dots then sets dark dots where the cover is dark. */
    val darkInk: Boolean
        get() = ColorUtils.calculateLuminance(opaque(words)) < ColorUtils.calculateLuminance(opaque(ground))

    private fun sets(role: InkRole): Int? = css.color(role, night)

    private fun amsel(day: Color, atNight: Color): Int = (if (night) atNight else day).toArgb()

    /** The paper on the play cell, where it stands out there as on Amsel's own; else black or white. */
    private fun readableOn(play: Int, ground: Int): Int {
        val paper = opaque(ground)
        val cell = ColorUtils.compositeColors(play, paper)
        if (ColorUtils.calculateContrast(paper, cell) >= GLYPH_CONTRAST) return paper
        val black = ColorUtils.calculateContrast(BLACK, cell) >= ColorUtils.calculateContrast(WHITE, cell)
        return if (black) BLACK else WHITE
    }
}

/**
 * Day, night or both, as Amsel's theme asks: it fixes one, or leaves it to the phone. Before Android 12 a launcher
 * cannot switch, so [nightNow], the phone's mode as the widget is drawn, decides.
 */
internal class DayOrNight(theme: ThemeMode, nightNow: Boolean) {
    private val mode = when {
        theme != ThemeMode.System -> theme
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> ThemeMode.System
        nightNow -> ThemeMode.Dark
        else -> ThemeMode.Light
    }

    fun <T> both(day: T, night: T): Pair<T, T> = when (mode) {
        ThemeMode.System -> day to night
        ThemeMode.Light -> day to day
        ThemeMode.Dark -> night to night
    }

    operator fun invoke(day: Int, night: Int): DayNightColor = both(day, night).let {
        DayNightColor(it.first, it.second)
    }
}

/** At [share] of its own opacity. */
private fun faded(argb: Int, share: Float): Int =
    ColorUtils.setAlphaComponent(argb, (share * (argb ushr ALPHA)).roundToInt())

private fun opaque(argb: Int) = argb or BLACK

/** By day a 12% shade of the words, at night 18%, and deeper while pressed: as Amsel's own cells. */
private const val DAY_CELL = 0.12f
private const val NIGHT_CELL = 0.18f
private const val DAY_PRESSED = 0.2f
private const val NIGHT_PRESSED = 0.28f
private const val INK_PRESSED = 0.84f
private const val PANE = 0.5f

/** Amsel's secondary is about its ink at this share over its paper, by day and at night. */
private const val QUIET = 0.64f

/** As for any glyph that must be seen (WCAG's 3:1). */
private const val GLYPH_CONTRAST = 3.0

/** Dots' accent: tones where Amsel's ink on it keeps 4.5:1 and it keeps 3:1 to the paper or the night. */
private const val DOTS_DAY_ACCENT = 56.0
private const val DOTS_NIGHT_ACCENT = 72.0
private const val STEP = 10.0

private const val ALPHA = 24
private const val BLACK = 0xFF000000.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()
