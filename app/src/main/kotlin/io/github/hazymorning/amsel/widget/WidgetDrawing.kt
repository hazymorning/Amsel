package io.github.hazymorning.amsel.widget

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.LayoutRes

internal class WidgetDrawing(
    val context: Context,
    val text: WidgetTextMetrics,
    val id: Int,
    val setup: WidgetSetup,
    val content: WidgetContent,
    val pictures: WidgetBitmaps,
    clearInk: Boolean,
    val taps: Boolean,
    val nowPlaying: Boolean,
    theme: WidgetTheme,
) {
    private val configuration = context.resources.configuration
    val rightToLeft = configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    val pick = DayOrNight(
        theme.mode,
        nightNow = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )
    val background = WidgetBackground.of(setup.style, pictures.scheme, clearInk, theme.mode, pick, theme.css)
    val colors = background.colors
    val ink = background.ink
    val radius = theme.css.radius
    val showsBird = theme.css.showsBird

    val tonedBackdrop by lazy { pictures.backdrop?.let(::toned) }

    fun px(dp: Float): Int = context.px(dp)

    fun views(@LayoutRes layout: Int) = RemoteViews(context.packageName, layout)
}
