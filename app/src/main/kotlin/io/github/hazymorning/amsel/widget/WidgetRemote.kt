package io.github.hazymorning.amsel.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.core.graphics.alpha
import io.github.hazymorning.amsel.MainActivity
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.navigation.DeepLink
import kotlin.math.roundToInt

internal fun open(context: Context, opening: DeepLink?): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (opening != null) intent.setAction(Intent.ACTION_VIEW).setData(opening.link)
    return PendingIntent.getActivity(
        context,
        opening?.ordinal ?: -1,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

internal fun RemoteViews.shows(id: Int, shown: Boolean) = setViewVisibility(id, if (shown) View.VISIBLE else View.GONE)

internal fun RemoteViews.textColor(context: Context, id: Int, @ColorRes color: Int, ink: DayNightColor?) = when {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> setTextColor(id, ink?.day ?: context.getColor(color))
    ink == null -> setColorStateList(id, "setTextColor", color)
    else -> tint(id, "setTextColor", ink)
}

internal fun RemoteViews.glyphColor(context: Context, id: Int, @ColorRes color: Int, ink: DayNightColor?) = when {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> {
        val argb = ink?.day ?: context.getColor(color)
        setInt(id, "setColorFilter", argb or Color.BLACK)
        setInt(id, "setImageAlpha", argb.alpha)
    }

    ink == null -> setColorStateList(id, "setImageTintList", color)

    else -> tint(id, "setImageTintList", ink)
}

internal fun RemoteViews.backgroundColor(id: Int, color: DayNightColor?) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        tint(id, "setBackgroundTintList", color)
    } else if (color != null) {
        setInt(id, "setBackgroundColor", color.day)
    }
}

internal fun RemoteViews.corners(id: Int, radius: Float?, fit: WidgetFit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    if (radius == null) {
        setViewOutlinePreferredRadiusDimen(id, R.dimen.widget_radius)
    } else {
        val most = minOf(MOST_RADIUS, minOf(fit.width, fit.height) * ROUNDEST)
        setViewOutlinePreferredRadius(id, radius.coerceAtMost(most), TypedValue.COMPLEX_UNIT_DIP)
    }
}

internal fun RemoteViews.image(id: Int, picture: DayNightBitmap) {
    if (picture.day === picture.night || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        setImageViewBitmap(id, picture.day)
    } else {
        setIcon(id, "setImageIcon", Icon.createWithBitmap(picture.day), Icon.createWithBitmap(picture.night))
    }
}

internal fun RemoteViews.imageTint(id: Int, color: DayNightColor?) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) tint(id, "setImageTintList", color)
}

internal fun RemoteViews.cellBackground(
    id: Int,
    @DrawableRes resource: Int,
    rest: DayNightColor?,
    pressed: DayNightColor?,
) {
    val tints = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    setInt(id, "setBackgroundResource", if (tints && rest != null) R.drawable.widget_cell_tint else resource)
    if (tints) tint(id, "setBackgroundTintList", rest, pressed)
}

@RequiresApi(Build.VERSION_CODES.S)
private fun RemoteViews.tint(id: Int, method: String, rest: DayNightColor?, pressed: DayNightColor? = rest) =
    setColorStateList(id, method, states(rest?.day, pressed?.day), states(rest?.night, pressed?.night))

private fun states(rest: Int?, pressed: Int?): ColorStateList? {
    if (rest == null || pressed == null) return null
    return ColorStateList(arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()), intArrayOf(pressed, rest))
}

internal fun Context.px(dp: Float): Int = (dp * resources.displayMetrics.density).roundToInt().coerceAtLeast(0)

private const val MOST_RADIUS = 32f

private const val ROUNDEST = 0.4f
