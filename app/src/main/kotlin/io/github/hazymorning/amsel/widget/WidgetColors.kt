package io.github.hazymorning.amsel.widget

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.theme.ThemeMode

/**
 * Colour: a card in the cover's colour; Fade: the whole cover behind, its colour fading over it; Glow: the cover
 * blurred behind its sharp self; Dots: the cover as dots in one ink; Phone: the system's colours; Clear: no background.
 */
enum class WidgetStyle(val id: String, @StringRes val label: Int, @StringRes val note: Int) {
    Colour("cover", R.string.widget_look_colour, R.string.widget_look_colour_note),
    Fade("art", R.string.widget_look_fade, R.string.widget_look_fade_note),
    Glow("glow", R.string.widget_look_glow, R.string.widget_look_glow_note),
    Dots("dots", R.string.widget_look_dots, R.string.widget_look_dots_note),
    Phone("plain", R.string.widget_look_phone, R.string.widget_look_phone_note),
    Clear("clear", R.string.widget_look_clear, R.string.widget_look_clear_note),
    ;

    val coverBehind: Boolean get() = this == Fade

    val coverColours: Boolean get() = this != Phone && this != Clear

    companion object {
        /** Earlier looks: Tinted lay over the whole cover, as Fade does; Smoked was dark glass, as Glow at night. */
        fun of(id: String?): WidgetStyle = when (id) {
            "tinted" -> Fade
            "smoked" -> Glow
            else -> entries.firstOrNull { it.id == id } ?: Colour
        }
    }
}

internal enum class WidgetColors(
    @ColorRes val words: Int,
    @ColorRes val quiet: Int,
    @ColorRes val glyph: Int,
    @ColorRes val onDisc: Int,
    @DrawableRes val cell: Int,
    @DrawableRes val playCell: Int,
    @ColorRes val cellColor: Int,
    @DrawableRes val bare: Int,
) {
    Cover(
        R.color.widget_words_cover,
        R.color.widget_quiet_cover,
        R.color.widget_glyph_cover,
        R.color.widget_on_disc_cover,
        R.drawable.widget_cell_cover,
        R.drawable.widget_cell_play_cover,
        R.color.widget_cell_cover,
        R.drawable.widget_bare_cover,
    ),
    CoverDark(
        R.color.widget_words_cover_dark,
        R.color.widget_quiet_cover_dark,
        R.color.widget_glyph_cover_dark,
        R.color.widget_on_disc_cover_dark,
        R.drawable.widget_cell_cover_dark,
        R.drawable.widget_cell_play_cover_dark,
        R.color.widget_cell_cover_dark,
        R.drawable.widget_bare_cover_dark,
    ),
    Phone(
        R.color.widget_words_phone,
        R.color.widget_quiet_phone,
        R.color.widget_glyph_phone,
        R.color.widget_on_disc_phone,
        R.drawable.widget_cell_phone,
        R.drawable.widget_cell_play_phone,
        R.color.widget_cell_phone,
        R.drawable.widget_bare_phone,
    ),
    ClearInk(
        R.color.widget_words_clear_ink,
        R.color.widget_quiet_clear_ink,
        R.color.widget_glyph_clear_ink,
        R.color.widget_on_disc_clear_ink,
        R.drawable.widget_cell_clear_ink,
        R.drawable.widget_cell_play_clear_ink,
        R.color.widget_cell_clear_ink,
        R.drawable.widget_bare_clear_ink,
    ),
    ClearPaper(
        R.color.widget_words_clear_paper,
        R.color.widget_quiet_clear_paper,
        R.color.widget_glyph_clear_paper,
        R.color.widget_on_disc_clear_paper,
        R.drawable.widget_cell_clear_paper,
        R.drawable.widget_cell_play_clear_paper,
        R.color.widget_cell_clear_paper,
        R.drawable.widget_bare_clear_paper,
    ),
}

internal class WidgetBackground(
    val colors: WidgetColors,
    @DrawableRes val rounded: Int,
    @DrawableRes val square: Int = rounded,
    val ink: WidgetInk? = null,
) {
    companion object {
        fun of(
            style: WidgetStyle,
            scheme: CoverScheme?,
            clearInk: Boolean,
            theme: ThemeMode,
            pick: DayOrNight,
            css: WidgetCss,
        ): WidgetBackground = when (style) {
            WidgetStyle.Phone -> WidgetBackground(
                WidgetColors.Phone,
                R.drawable.widget_background_phone,
                R.drawable.widget_background_phone_square,
            )

            WidgetStyle.Clear -> WidgetBackground(
                if (clearInk) WidgetColors.ClearInk else WidgetColors.ClearPaper,
                R.drawable.widget_background_clear,
            )

            else -> WidgetBackground(
                when (theme) {
                    ThemeMode.System -> WidgetColors.Cover
                    ThemeMode.Light -> WidgetColors.ClearInk
                    ThemeMode.Dark -> WidgetColors.CoverDark
                },
                R.drawable.widget_background_cover,
                R.drawable.widget_background_cover_square,
                WidgetInk.of(style, scheme, pick, css),
            )
        }
    }
}
