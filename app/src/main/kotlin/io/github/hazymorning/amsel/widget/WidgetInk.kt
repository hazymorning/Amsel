package io.github.hazymorning.amsel.widget

import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlin.math.roundToInt

/** A colour by day and at night, as ARGB: from Android 12 the launcher shows the one its theme asks for. */
internal data class DayNightColor(val day: Int, val night: Int) {
    fun alpha(day: Float, night: Float = day) = DayNightColor(withAlpha(this.day, day), withAlpha(this.night, night))

    fun at(night: Boolean): Int = if (night) this.night else day

    fun over(ground: DayNightColor) =
        DayNightColor(ColorUtils.compositeColors(day, ground.day), ColorUtils.compositeColors(night, ground.night))
}

/** The colours of a look that takes them from the cover, each by day and at night. */
internal class WidgetInk(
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
) {
    /** Over Fade's cover every cell stands on its ground, nearly opaque, so its glyph reads. */
    private fun backed() =
        WidgetInk(ground, words, quiet, play, playPressed, onPlay, ground.alpha(BACKED), cellPressed.over(ground), cell)

    companion object {
        /** Without a cover, Amsel's own paper and ink. */
        fun of(style: WidgetStyle, scheme: CoverScheme?, pick: DayOrNight): WidgetInk {
            val ink = when {
                scheme == null -> amsel(pick)
                style == WidgetStyle.Dots -> dots(scheme, pick)
                else -> cover(scheme, pick)
            }
            return if (style == WidgetStyle.Fade) ink.backed() else ink
        }

        /** Material's content scheme: a container in the cover's colour, as Android's media controls lie on. */
        private fun cover(scheme: CoverScheme, pick: DayOrNight): WidgetInk {
            val words = pick(scheme.neutral(10.0), scheme.neutral(95.0))
            return WidgetInk(
                ground = pick(scheme.accent(90.0), scheme.accent(30.0)),
                words = words,
                quiet = pick(scheme.neutralVariant(30.0), scheme.neutralVariant(80.0)),
                play = pick(scheme.accent(40.0), scheme.accent(90.0)),
                playPressed = pick(scheme.accent(30.0), scheme.accent(80.0)),
                onPlay = pick(scheme.neutral(99.0), scheme.neutral(10.0)),
                cell = words.alpha(DAY_CELL, NIGHT_CELL),
                cellPressed = words.alpha(DAY_PRESSED, NIGHT_PRESSED),
                barePressed = words.alpha(DAY_CELL, NIGHT_CELL),
            )
        }

        /** One ink on Amsel's paper or night, the cover's most vivid colour the one accent. */
        private fun dots(scheme: CoverScheme, pick: DayOrNight): WidgetInk {
            val play = pick(scheme.vivid(DOTS_DAY_ACCENT), scheme.vivid(DOTS_NIGHT_ACCENT))
            val pressed = pick(scheme.vivid(DOTS_DAY_ACCENT - STEP), scheme.vivid(DOTS_NIGHT_ACCENT - STEP))
            val onPlay = pick(onAccent(play.day), onAccent(play.night))
            val amsel = amsel(pick)
            return amsel.run { WidgetInk(ground, words, quiet, play, pressed, onPlay, cell, cellPressed, barePressed) }
        }

        private fun amsel(pick: DayOrNight): WidgetInk {
            val words = pick(Day.Ink.toArgb(), Night.Ink.toArgb())
            val ground = pick(Day.Background.toArgb(), Night.Background.toArgb())
            return WidgetInk(
                ground = ground,
                words = words,
                quiet = pick(Day.Secondary.toArgb(), Night.Secondary.toArgb()),
                play = words,
                playPressed = words.alpha(INK_PRESSED).over(ground),
                onPlay = ground,
                cell = words.alpha(DAY_CELL, NIGHT_CELL),
                cellPressed = words.alpha(DAY_PRESSED, NIGHT_PRESSED),
                barePressed = words.alpha(DAY_CELL, NIGHT_CELL),
            )
        }

        /** Amsel's ink or paper on the accent, whichever stands out more. */
        private fun onAccent(accent: Int): Int {
            val ink = Day.Ink.toArgb()
            val paper = Day.Background.toArgb()
            val inkStandsOut = ColorUtils.calculateContrast(ink, accent) >= ColorUtils.calculateContrast(paper, accent)
            return if (inkStandsOut) ink else paper
        }

        /** By day a 12% shade of the words, at night 18%, and deeper while pressed: as Amsel's own cells. */
        private const val DAY_CELL = 0.12f
        private const val NIGHT_CELL = 0.18f
        private const val DAY_PRESSED = 0.2f
        private const val NIGHT_PRESSED = 0.28f
        private const val INK_PRESSED = 0.84f

        /** Fade's cells over the cover: enough of the ground that a glyph keeps 3:1 over white or black. */
        private const val BACKED = 0.9f

        /** Dots' accent: tones where Amsel's ink on it keeps 4.5:1 and it keeps 3:1 to the paper or the night. */
        private const val DOTS_DAY_ACCENT = 56.0
        private const val DOTS_NIGHT_ACCENT = 72.0
        private const val STEP = 10.0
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

private fun withAlpha(argb: Int, alpha: Float) = ColorUtils.setAlphaComponent(argb, (alpha * OPAQUE).roundToInt())

private const val OPAQUE = 255
