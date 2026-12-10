package io.github.hazymorning.amsel.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import io.github.hazymorning.amsel.MainActivity
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.navigation.DeepLink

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

/**
 * [ink], a colour taken from the cover by day and at night, or else [color] by resource; from Android 12 the
 * launcher resolves day and night itself. Before, the colour for now: [ink] then holds one colour twice.
 */
internal fun RemoteViews.textColor(context: Context, id: Int, @ColorRes color: Int, ink: DayNightColor? = null) {
    when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> setTextColor(id, ink?.day ?: context.getColor(color))
        ink != null -> setColorStateList(id, "setTextColor", states(ink.day), states(ink.night))
        else -> setColorStateList(id, "setTextColor", color)
    }
}

/**
 * As [textColor]. Before Android 12 the colour filter (SRC_ATOP) would let the white glyph show through a
 * translucent colour, so the colour goes on opaque and its alpha as the image's alpha.
 */
internal fun RemoteViews.glyphColor(context: Context, id: Int, @ColorRes color: Int, ink: DayNightColor? = null) {
    when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> {
            val argb = ink?.day ?: context.getColor(color)
            setInt(id, "setColorFilter", argb or OPAQUE)
            setInt(id, "setImageAlpha", argb ushr ALPHA_SHIFT)
        }

        ink != null -> setColorStateList(id, "setImageTintList", states(ink.day), states(ink.night))

        else -> setColorStateList(id, "setImageTintList", color)
    }
}

/**
 * The background's colour; null clears the tint, which a launcher would otherwise keep on a reused view. Before
 * Android 12 nothing tints: the colour replaces the background, whose corners are square there.
 */
internal fun RemoteViews.paper(id: Int, ground: DayNightColor?) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        if (ground != null) setInt(id, "setBackgroundColor", ground.day)
        return
    }
    if (ground == null) {
        setColorStateList(id, "setBackgroundTintList", null)
    } else {
        setColorStateList(id, "setBackgroundTintList", states(ground.day), states(ground.night))
    }
}

/**
 * From Android 12, the outline [id] clips to: [radius] in dp, as far as [fit] takes it, or else the launcher's. Set
 * on every draw, as a launcher can reapply onto a view that keeps an earlier outline.
 */
internal fun RemoteViews.corners(id: Int, radius: Float?, fit: WidgetFit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    if (radius == null) {
        setViewOutlinePreferredRadiusDimen(id, R.dimen.widget_radius)
    } else {
        // At most about the roundest launcher's, and never a circle, nor a cover clipped to one.
        val most = minOf(MOST_RADIUS, minOf(fit.width, fit.height) * ROUNDEST)
        setViewOutlinePreferredRadius(id, radius.coerceAtMost(most), TypedValue.COMPLEX_UNIT_DIP)
    }
}

/** [day], or [night] where the launcher is dark; one picture when both are the same ([DayOrNight.both]). */
internal fun RemoteViews.image(id: Int, day: Bitmap, night: Bitmap) {
    if (day === night || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        setImageViewBitmap(id, day)
    } else {
        setIcon(id, "setImageIcon", Icon.createWithBitmap(day), Icon.createWithBitmap(night))
    }
}

/** From Android 12, an image's tint by day and at night, blended as its layout says; null clears it. */
internal fun RemoteViews.imageTint(id: Int, tint: DayNightColor?) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    if (tint == null) {
        setColorStateList(id, "setImageTintList", null)
    } else {
        setColorStateList(id, "setImageTintList", states(tint.day), states(tint.night))
    }
}

/**
 * A cell as [resource] draws it, or from Android 12 in a look's own colours: one white shape tinted at [rest] and
 * while [pressed], since a tint would scale a translucent resource's alpha. Without them the tint is cleared.
 */
internal fun RemoteViews.cellBackground(
    id: Int,
    @DrawableRes resource: Int,
    rest: DayNightColor?,
    pressed: DayNightColor?,
) {
    val tinted = rest != null && pressed != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    setInt(id, "setBackgroundResource", if (tinted) R.drawable.widget_cell_tint else resource)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    if (rest == null || pressed == null) {
        setColorStateList(id, "setBackgroundTintList", null)
    } else {
        setColorStateList(id, "setBackgroundTintList", states(rest.day, pressed.day), states(rest.night, pressed.night))
    }
}

private fun states(rest: Int, pressed: Int = rest) =
    ColorStateList(arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()), intArrayOf(pressed, rest))

private const val OPAQUE = 0xFF000000.toInt()
private const val ALPHA_SHIFT = 24
private const val MOST_RADIUS = 32f

/** Of the shorter side. */
private const val ROUNDEST = 0.4f
