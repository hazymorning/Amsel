package io.github.hazymorning.amsel.widget

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.theme.ThemeMode

/**
 * Colour: a card in the cover's colour; Fade: the whole cover behind, its colour fading over it from the words;
 * Glow: the cover blurred behind its sharp self; Dots: the cover as dots in one ink, its colour the one accent;
 * Phone: the system's colours; Clear: no background. The first four are light or dark as Amsel's theme.
 */
enum class WidgetStyle(val id: String) {
    Colour("cover"),
    Fade("art"),
    Glow("glow"),
    Dots("dots"),
    Phone("plain"),
    Clear("clear"),
    ;

    /** The cover fills the widget, so none stands beside the words. */
    val coverBehind: Boolean get() = this == Fade

    /** Ground, words and cells in colours taken from the cover ([WidgetInk]). */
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

internal class WidgetBackground(
    val tone: WidgetColors,
    @DrawableRes val background: Int,
    /** As [background] with square corners, for the outline the style sheet rounds ([WidgetCss.radius]). */
    @DrawableRes val square: Int = background,
    /** The looks in the cover's colours ([WidgetStyle.coverColours]); the others keep their resources. */
    val ink: WidgetInk? = null,
) {
    companion object {
        /** [clearInk] (dark text on the wallpaper) applies to [WidgetStyle.Clear] only. */
        fun of(
            style: WidgetStyle,
            scheme: CoverScheme?,
            clearInk: Boolean,
            theme: ThemeMode,
            pick: DayOrNight = DayOrNight(theme, nightNow = false),
            css: WidgetCss = WidgetCss.None,
        ): WidgetBackground = when (style) {
            WidgetStyle.Phone -> WidgetBackground(
                WidgetColors.Plain,
                R.drawable.widget_background_plain,
                R.drawable.widget_background_plain_square,
            )

            WidgetStyle.Clear -> WidgetBackground(
                if (clearInk) WidgetColors.ClearInk else WidgetColors.ClearPaper,
                R.drawable.widget_background_clear,
            )

            // The resources only shade a pressed bare cell; ClearInk has no night colours and Dark is light by day.
            else -> WidgetBackground(
                when (theme) {
                    ThemeMode.System -> WidgetColors.Light
                    ThemeMode.Light -> WidgetColors.ClearInk
                    ThemeMode.Dark -> WidgetColors.Dark
                },
                R.drawable.widget_background_cover,
                R.drawable.widget_background_cover_square,
                WidgetInk.of(style, scheme, pick, css),
            )
        }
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

/** From Android 12 a new palette, taken from the wallpaper or picked, reaches an app as a configuration change. */
internal class ConfigurationListener(private val context: Context, changed: () -> Unit) {
    private val callbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) = changed()

        @Deprecated("Deprecated in Android; there is nothing to free here.")
        override fun onLowMemory() = Unit
    }

    fun listen(on: Boolean) {
        if (on) context.registerComponentCallbacks(callbacks) else context.unregisterComponentCallbacks(callbacks)
    }
}
