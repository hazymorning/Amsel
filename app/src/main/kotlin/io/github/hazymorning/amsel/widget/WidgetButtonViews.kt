package io.github.hazymorning.amsel.widget

import android.app.PendingIntent
import android.graphics.Bitmap
import android.view.Gravity
import android.widget.RemoteViews
import androidx.annotation.IdRes
import androidx.annotation.LayoutRes
import androidx.compose.ui.geometry.Offset
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.navigation.DeepLink

internal typealias IndexedSlot = IndexedValue<WidgetSlot>

internal fun WidgetSetup.shown(content: WidgetContent, room: Int): List<IndexedSlot> =
    standing(slots.withIndex().filter { it.value.button.availableIn(content) }, room) { it.value.button }

internal fun WidgetDrawing.shown(fit: WidgetFit): List<IndexedSlot> = setup.shown(content, fit.buttons)

internal fun WidgetDrawing.buttonRow(
    @LayoutRes layout: Int,
    @IdRes id: Int,
    buttons: List<IndexedSlot>,
    inset: Int,
    fit: WidgetFit,
) = views(layout).apply {
    if (buttons.size < fit.columns) {
        setFloat(id, "setWeightSum", fit.columns.toFloat())
        setInt(id, "setGravity", Gravity.CENTER_HORIZONTAL)
    }
    for (button in buttons) addView(id, buttonCell(button, R.layout.widget_cell, inset, fit))
}

internal fun WidgetDrawing.buttonCell(button: IndexedSlot, @LayoutRes layout: Int, inset: Int, fit: WidgetFit) =
    views(layout).apply {
        val slot = button.value
        val face = face(slot, fit)
        shows(R.id.widget_face, face != null)
        shows(R.id.widget_glyph, face == null)
        if (face != null) {
            setImageViewBitmap(R.id.widget_face, face)
            bareBackground(this, R.id.widget_cell_shape)
        } else {
            val shades = setup.cells == WidgetCells.All
            styleButton(this, slot.button, R.id.widget_cell_shape, R.id.widget_glyph, shades)
        }
        setViewPadding(R.id.widget_cell, 0, inset, 0, inset)
        setContentDescription(R.id.widget_cell, slot.label(context, content))
        if (taps) setOnClickPendingIntent(R.id.widget_cell, press(button))
    }

private fun WidgetDrawing.face(slot: WidgetSlot, fit: WidgetFit): Bitmap? {
    val art = slot.item?.art ?: return null
    val (width, height) = cellSize(fit, setup.cells == WidgetCells.None) ?: return null
    return pictures.faces[faceKey(art, px(width), px(height))]
}

/** A tile without a button shows the speaker. */
internal fun WidgetDrawing.styleButton(
    views: RemoteViews,
    button: WidgetButton?,
    cell: Int,
    glyph: Int,
    shades: Boolean,
) = with(views) {
    val play = button == WidgetButton.PlayPause
    val filled = play && setup.cells != WidgetCells.None
    when {
        filled -> cellBackground(cell, colors.playCell, ink?.play, ink?.playPressed)
        shades -> cellBackground(cell, colors.cell, ink?.cell, ink?.cellPressed)
        else -> bareBackground(this, cell)
    }
    val drawn = button?.glyphFor(content) ?: R.drawable.ic_speaker
    setImageViewResource(glyph, drawn)
    when {
        filled -> glyphColor(context, glyph, colors.onDisc, ink?.onPlay)
        button?.isOff(content) == true -> glyphColor(context, glyph, colors.quiet, ink?.quiet)
        else -> glyphColor(context, glyph, colors.glyph, ink?.glyph)
    }
    val (x, y) = if (play) Offset.Zero else text.offCentre(drawn, WidgetSizes.GLYPH) * 2f
    setViewPadding(cell, px(-x), px(-y), px(x), px(y))
}

private fun WidgetDrawing.bareBackground(views: RemoteViews, cell: Int) =
    views.cellBackground(cell, colors.bare, ink?.barePressed?.alpha(0f), ink?.barePressed)

internal fun WidgetDrawing.press(button: IndexedSlot): PendingIntent {
    val opens = when (button.value.button) {
        WidgetButton.Speakers -> DeepLink.Speakers
        WidgetButton.UpNext -> DeepLink.UpNext
        WidgetButton.Group -> DeepLink.Group
        else -> return WidgetTapReceiver.pending(context, id, button.index, shownPlaying = content.playing)
    }
    return open(context, opens)
}
