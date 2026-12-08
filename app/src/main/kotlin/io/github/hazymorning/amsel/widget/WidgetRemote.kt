package io.github.hazymorning.amsel.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import io.github.hazymorning.amsel.MainActivity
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

/** By resource from Android 12, so the launcher resolves day and night itself; before, the current colour. */
internal fun RemoteViews.textColor(context: Context, id: Int, @ColorRes color: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        setColorStateList(id, "setTextColor", color)
    } else {
        setTextColor(id, context.getColor(color))
    }
}

/**
 * Before Android 12 the colour filter (SRC_ATOP) would let the white glyph show through a translucent
 * colour, so the colour goes on opaque and its alpha as the image's alpha.
 */
internal fun RemoteViews.glyphColor(context: Context, id: Int, @ColorRes color: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        setColorStateList(id, "setImageTintList", color)
    } else {
        val argb = context.getColor(color)
        setInt(id, "setColorFilter", argb or OPAQUE)
        setInt(id, "setImageAlpha", argb ushr ALPHA_SHIFT)
    }
}

/**
 * Null clears the tint, which a launcher would otherwise keep on a reused view. Before Android 12 nothing tints:
 * a paper the same by day and at night replaces the background, whose corners are square there.
 */
internal fun RemoteViews.paper(id: Int, paper: WidgetPaper?) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        if (paper != null && paper.day == paper.night) setInt(id, "setBackgroundColor", paper.day)
        return
    }
    val day = paper?.let { ColorStateList.valueOf(it.day) }
    val night = paper?.let { ColorStateList.valueOf(it.night) }
    setColorStateList(id, "setBackgroundTintList", day, night)
}

/** Earlier versions tinted the play cell; a launcher may keep that tint on a reused view. From Android 12. */
internal fun RemoteViews.clearTint(id: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setColorStateList(id, "setBackgroundTintList", null)
}

private const val OPAQUE = 0xFF000000.toInt()
private const val ALPHA_SHIFT = 24
