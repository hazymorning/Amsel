package io.github.hazymorning.amsel.widget

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.graphics.ColorUtils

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
            // No wallpaper service: a Clear widget follows the wallpaper at its next draw.
        }
    }
}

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
