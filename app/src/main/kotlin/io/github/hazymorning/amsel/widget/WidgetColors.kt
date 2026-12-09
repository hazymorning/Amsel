package io.github.hazymorning.amsel.widget

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.theme.CoverColors
import io.github.hazymorning.amsel.ui.theme.Day
import io.github.hazymorning.amsel.ui.theme.Night
import io.github.hazymorning.amsel.ui.theme.ThemeMode

/**
 * Cover: Now Playing's paper, leaning toward the cover's hue; Art: the cover behind everything under its deep
 * colour; Tinted: the cover behind everything in its own tones; Plain: the system's colours; Smoked: dark glass
 * over the wallpaper; Clear: no background.
 */
enum class WidgetStyle(val id: String) {
    Cover("cover"),
    Art("art"),
    Tinted("tinted"),
    Plain("plain"),
    Smoked("smoked"),
    Clear("clear"),
    ;

    /** The cover lies behind everything, so none stands beside the words. */
    val coverBehind: Boolean get() = this == Art || this == Tinted

    /** Words, glyphs and the play cell in the cover's colours ([CoverScheme]), as Android's media controls. */
    val coverColours: Boolean get() = coverBehind || this == Smoked

    companion object {
        /** The darkened cover of earlier versions is now Cover too. */
        fun of(id: String?): WidgetStyle = entries.firstOrNull { it.id == id } ?: Cover
    }
}

/** By resource, not ARGB, so the launcher resolves day and night itself. */
internal enum class WidgetColors(
    @ColorRes val words: Int,
    @ColorRes val quiet: Int,
    @ColorRes val glyph: Int,
    /** The glyph on the filled play cell. */
    @ColorRes val onDisc: Int,
    @DrawableRes val cell: Int,
    @DrawableRes val playCell: Int,
    /** The cell's colour, which also tints an empty cover. */
    @ColorRes val cellColor: Int,
    /** Transparent but for the cell's shade while pressed. */
    @DrawableRes val bare: Int,
) {
    Light(
        R.color.widget_words_light,
        R.color.widget_quiet_light,
        R.color.widget_glyph_light,
        R.color.widget_on_disc_light,
        R.drawable.widget_cell_light,
        R.drawable.widget_cell_play_light,
        R.color.widget_cell_light,
        R.drawable.widget_bare_light,
    ),
    Dark(
        R.color.widget_words_dark,
        R.color.widget_quiet_dark,
        R.color.widget_glyph_dark,
        R.color.widget_on_disc_dark,
        R.drawable.widget_cell_dark,
        R.drawable.widget_cell_play_dark,
        R.color.widget_cell_dark,
        R.drawable.widget_bare_dark,
    ),
    Plain(
        R.color.widget_words_plain,
        R.color.widget_quiet_plain,
        R.color.widget_glyph_plain,
        R.color.widget_on_disc_plain,
        R.drawable.widget_cell_plain,
        R.drawable.widget_cell_play_plain,
        R.color.widget_cell_plain,
        R.drawable.widget_bare_plain,
    ),
    ClearInk(
        R.color.widget_words_ink,
        R.color.widget_quiet_ink,
        R.color.widget_glyph_ink,
        R.color.widget_on_disc_ink,
        R.drawable.widget_cell_ink,
        R.drawable.widget_cell_play_ink,
        R.color.widget_cell_ink,
        R.drawable.widget_bare_ink,
    ),
    ClearPaper(
        R.color.widget_words_paper,
        R.color.widget_quiet_paper,
        R.color.widget_glyph_paper,
        R.color.widget_on_disc_paper,
        R.drawable.widget_cell_paper,
        R.drawable.widget_cell_play_paper,
        R.color.widget_cell_paper,
        R.drawable.widget_bare_paper,
    ),
}

/** Now Playing's page for one cover, by day and at night, as ARGB. */
internal class WidgetPaper(val day: Int, val night: Int)

internal class WidgetBackground(
    val tone: WidgetColors,
    @DrawableRes val background: Int,
    /** Tints [background] from Android 12; before, its own colour shows, the plain paper. */
    val paper: WidgetPaper? = null,
    /** Over [tone] for the words and glyphs, and from Android 12, which can tint a cell, for the play cell. */
    val cover: CoverScheme? = null,
) {
    companion object {
        /**
         * [clearInk] (dark text on the wallpaper) applies to [WidgetStyle.Clear] only, [scheme] to the looks in
         * the cover's colours. Cover follows Amsel's own theme from Android 12, as Now Playing does; before, the
         * phone's.
         */
        fun of(
            style: WidgetStyle,
            hue: CoverColors?,
            clearInk: Boolean,
            theme: ThemeMode,
            scheme: CoverScheme? = null,
        ): WidgetBackground = when (style) {
            WidgetStyle.Cover -> {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) theme else ThemeMode.System
                val day = (hue?.tint(Day.Background, night = false) ?: Day.Background).toArgb()
                val night = (hue?.tint(Night.Background, night = true) ?: Night.Background).toArgb()
                when (mode) {
                    ThemeMode.System -> WidgetBackground(WidgetColors.Light, COVER, WidgetPaper(day, night))

                    // ClearInk has no night colours and Dark is light text by day too: both hold either way.
                    ThemeMode.Light -> WidgetBackground(WidgetColors.ClearInk, COVER, WidgetPaper(day, day))

                    ThemeMode.Dark -> WidgetBackground(WidgetColors.Dark, COVER, WidgetPaper(night, night))
                }
            }

            WidgetStyle.Art, WidgetStyle.Tinted -> {
                val deep = scheme?.deep?.let { WidgetPaper(it, it) }
                WidgetBackground(WidgetColors.Dark, R.drawable.widget_background_art, deep, scheme)
            }

            WidgetStyle.Plain -> WidgetBackground(WidgetColors.Plain, R.drawable.widget_background_plain)

            WidgetStyle.Smoked -> WidgetBackground(WidgetColors.Dark, R.drawable.widget_background_smoked, null, scheme)

            WidgetStyle.Clear -> WidgetBackground(
                if (clearInk) WidgetColors.ClearInk else WidgetColors.ClearPaper,
                R.drawable.widget_background_clear,
            )
        }

        private val COVER = R.drawable.widget_background_cover
    }
}

internal fun wallpaperWantsDarkText(context: Context): Boolean {
    val colors = wallpaperColors(context) ?: return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
    }
    return ColorUtils.calculateLuminance(colors.primaryColor.toArgb()) > LIGHT_WALLPAPER
}

internal fun wallpaperColor(context: Context): Int? = wallpaperColors(context)?.primaryColor?.toArgb()

private fun wallpaperColors(context: Context): WallpaperColors? = try {
    WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
} catch (e: RuntimeException) {
    // No wallpaper service, or it refuses: light text, which suits most wallpapers.
    null
}

private const val LIGHT_WALLPAPER = 0.5

internal class WallpaperColorsListener(private val context: Context, changed: () -> Unit) {
    private val listener = WallpaperManager.OnColorsChangedListener { _, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) changed()
    }

    fun listen(on: Boolean) {
        val wallpapers = WallpaperManager.getInstance(context)
        try {
            if (on) {
                wallpapers.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
            } else {
                wallpapers.removeOnColorsChangedListener(listener)
            }
        } catch (e: RuntimeException) {
            // No wallpaper service: a Clear widget picks up wallpaper changes at its next draw.
        }
    }
}
