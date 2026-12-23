package io.github.hazymorning.amsel.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews

internal class WidgetBitmaps(
    val scheme: CoverScheme? = null,
    val backdrop: Bitmap? = null,
    val glow: DayNightBitmap? = null,
    val art: Map<Int, Bitmap> = emptyMap(),
    val dots: Map<Int, DayNightBitmap> = emptyMap(),
    val faces: Map<String, Bitmap> = emptyMap(),
    val tiles: Map<Int, Bitmap> = emptyMap(),
    val blanks: Map<Int, Bitmap> = emptyMap(),
)

internal fun faceKey(art: String, width: Int, height: Int): String = "$art@${width}x$height"

class WidgetViews(private val context: Context) {
    private val text = WidgetTextMetrics(context)

    /** Without a [content] every button counts, also one that has nothing to act on now. */
    fun fit(
        width: Float,
        height: Float,
        kind: WidgetKind,
        setup: WidgetSetup,
        content: WidgetContent? = null,
    ): WidgetFit {
        val buttons = if (content == null) setup.slots.size else setup.slots.count { it.button.availableIn(content) }
        val resting = content?.resting == true
        if (resting && buttons == 0) return restFit(width, height, setup.showsWords)
        return widgetFit(
            width,
            height,
            buttons,
            text.type,
            time = content?.hasTime == true,
            words = setup.showsWords,
            bare = setup.cells == WidgetCells.None,
            cover = !resting && !setup.style.coverBehind,
            keepsButtons = kind.keepsButtons,
            resting = resting,
        )
    }

    internal fun build(
        id: Int,
        setup: WidgetSetup,
        content: WidgetContent,
        fits: List<WidgetFit>,
        pictures: WidgetBitmaps,
        clearInk: Boolean,
        taps: Boolean = true,
        nowPlaying: Boolean = false,
        theme: WidgetTheme = WidgetTheme(),
    ): RemoteViews {
        val drawing = WidgetDrawing(context, text, id, setup, content, pictures, clearInk, taps, nowPlaying, theme)
        val sizes = fits.distinctBy { it.width to it.height }.take(MAX_SIZES)
        return when {
            sizes.size == 1 -> drawing.sized(sizes[0])

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                RemoteViews(sizes.associate { SizeF(it.width, it.height) to drawing.sized(it) })

            else -> RemoteViews(drawing.sized(sizes[1]), drawing.sized(sizes[0]))
        }
    }

    internal fun px(dp: Float): Int = context.px(dp)

    private companion object {
        const val MAX_SIZES = 16
    }
}
