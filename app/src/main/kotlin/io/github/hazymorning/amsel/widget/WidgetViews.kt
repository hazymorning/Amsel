package io.github.hazymorning.amsel.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews
import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.ui.theme.CoverColors
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlin.math.roundToInt

/** Made off the main thread before the views are built; maps keyed by side in px, [faces] by [faceKey]. */
@Immutable
class WidgetBitmaps(
    /** The cover's hue, which tints a Cover widget's paper as it tints Now Playing. */
    val hue: CoverColors? = null,
    /** The cover's colours, for the looks that take them ([WidgetStyle.coverColours]). */
    val scheme: CoverScheme? = null,
    /** The cover filling the widget: an Art widget's under [scrim], a Tinted widget's in [scheme]'s tones. */
    val backdrop: Bitmap? = null,
    val scrim: WidgetScrim? = null,
    /** Sharp covers: a bar's, a player's or a poster's, and a tile's without buttons. */
    val art: Map<Int, Bitmap> = emptyMap(),
    val faces: Map<String, Bitmap> = emptyMap(),
    /** A one-cell Play … button's cover. */
    val tiles: Map<Int, Bitmap> = emptyMap(),
    /** The blank cover shape: the empty cover, and the mask for the night tint. */
    val blanks: Map<Int, Bitmap> = emptyMap(),
)

internal fun faceKey(art: String, width: Int, height: Int): String = "$art@${width}x$height"

class WidgetViews(private val context: Context) {
    internal val text = WidgetTextMetrics(context)
    private val slots = WidgetSlots(context)
    private val density get() = context.resources.displayMetrics.density

    fun label(slot: WidgetSlot, look: WidgetContent): String = slots.label(slot, look)

    /** Counts every button, as the widget's page does. */
    fun fit(width: Float, height: Float, kind: WidgetKind, setup: WidgetSetup): WidgetFit =
        fit(width, height, kind, setup, setup.slots.size)

    /** Counts the buttons available in [look]; a resting widget without any rests ([WidgetForm.Rest]). */
    fun fit(width: Float, height: Float, kind: WidgetKind, setup: WidgetSetup, look: WidgetContent): WidgetFit {
        val buttons = setup.slots.count { it.button.availableIn(look) }
        if (look.resting && buttons == 0) return restFit(width, height, setup.showsWords)
        return fit(width, height, kind, setup, buttons, look.hasTime, resting = look.resting)
    }

    private fun fit(
        width: Float,
        height: Float,
        kind: WidgetKind,
        setup: WidgetSetup,
        buttons: Int,
        time: Boolean = false,
        resting: Boolean = false,
    ) = widgetFit(
        width,
        height,
        buttons,
        text.type,
        time,
        setup.showsWords,
        bare = setup.cells == WidgetCells.None,
        cover = !resting && !setup.style.coverBehind,
        keepsButtons = kind.keepsButtons,
        resting = resting,
    )

    /** Before Android 12, [fits] holds portrait then landscape, as [WidgetRenderer.sizes] lists them. */
    fun build(
        id: Int,
        setup: WidgetSetup,
        look: WidgetContent,
        fits: List<WidgetFit>,
        pictures: WidgetBitmaps,
        clearInk: Boolean,
        taps: Boolean = true,
        theme: ThemeMode = ThemeMode.System,
    ): RemoteViews {
        val drawing = WidgetDrawing(context, text, slots, id, setup, look, pictures, clearInk, taps, theme)
        val sizes = fits.distinctBy { it.width to it.height }.take(MAX_SIZES)
        return when {
            sizes.size == 1 -> drawing.views(sizes[0])

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                RemoteViews(sizes.associate { SizeF(it.width, it.height) to drawing.views(it) })

            else -> RemoteViews(drawing.views(sizes[1]), drawing.views(sizes[0]))
        }
    }

    private companion object {
        /** RemoteViews(Map) takes at most 16 sizes. */
        const val MAX_SIZES = 16
    }

    internal fun px(dp: Float): Int = (dp * density).roundToInt().coerceAtLeast(0)
}
