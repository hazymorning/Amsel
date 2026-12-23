package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.alpha
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlin.math.roundToInt

internal data class DayNightColor(val day: Int, val night: Int) {
    fun alpha(day: Float, night: Float = day) = DayNightColor(faded(this.day, day), faded(this.night, night))

    fun at(night: Boolean): Int = if (night) this.night else day

    fun over(ground: DayNightColor) =
        DayNightColor(ColorUtils.compositeColors(day, ground.day), ColorUtils.compositeColors(night, ground.night))
}

internal class DayNightBitmap(val day: Bitmap, val night: Bitmap)

internal class DayOrNight(theme: ThemeMode, nightNow: Boolean) {
    private val mode = when {
        theme != ThemeMode.System -> theme
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> ThemeMode.System
        nightNow -> ThemeMode.Dark
        else -> ThemeMode.Light
    }

    operator fun invoke(day: Int, night: Int): DayNightColor = both(day, night, ::DayNightColor)

    operator fun invoke(picture: DayNightBitmap): DayNightBitmap = both(picture.day, picture.night, ::DayNightBitmap)

    private inline fun <T, R> both(day: T, night: T, make: (T, T) -> R): R = when (mode) {
        ThemeMode.System -> make(day, night)
        ThemeMode.Light -> make(day, day)
        ThemeMode.Dark -> make(night, night)
    }
}

internal fun faded(argb: Int, share: Float): Int = ColorUtils.setAlphaComponent(argb, (share * argb.alpha).roundToInt())
