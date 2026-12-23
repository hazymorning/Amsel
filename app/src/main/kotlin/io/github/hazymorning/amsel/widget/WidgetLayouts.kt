package io.github.hazymorning.amsel.widget

import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.navigation.DeepLink
import io.github.hazymorning.amsel.widget.WidgetSizes.ART_TO_WORDS
import io.github.hazymorning.amsel.widget.WidgetSizes.BAR_CELL
import io.github.hazymorning.amsel.widget.WidgetSizes.CELL_HEIGHT
import io.github.hazymorning.amsel.widget.WidgetSizes.GAP
import io.github.hazymorning.amsel.widget.WidgetSizes.PADDING
import io.github.hazymorning.amsel.widget.WidgetSizes.REACH
import io.github.hazymorning.amsel.widget.WidgetSizes.WORDS_TO_CELLS

internal fun WidgetDrawing.sized(fit: WidgetFit): RemoteViews = when (fit.form) {
    WidgetForm.Tile -> tile(fit)
    WidgetForm.Pad -> pad(fit)
    WidgetForm.Line, WidgetForm.Card, WidgetForm.Poster -> column(fit)
    WidgetForm.Bar -> bar(fit)
    WidgetForm.Player -> player(fit)
    WidgetForm.Rest -> withBackground(R.layout.widget_rest, fit).also { rest(it, fit) }
}

private fun WidgetDrawing.column(fit: WidgetFit) = withBackground(R.layout.widget_column, fit).apply {
    val shown = shown(fit)
    val after = wordsAfter(shown)
    val align = when {
        fit.form == WidgetForm.Line -> WordsAlign.Middle
        after -> WordsAlign.Bottom
        else -> WordsAlign.Top
    }
    val top = if (fit.form == WidgetForm.Poster) PADDING else PADDING - align.reachAbove
    setViewPadding(R.id.widget_body, px(PADDING), px(top), px(PADDING), px(PADDING - align.reachBelow))
    val gap = if (shown.isEmpty()) 0 else px(WORDS_TO_CELLS)
    setViewPadding(R.id.widget_part, 0, if (after) gap else 0, 0, if (after) 0 else gap)
    setInt(R.id.widget_part, "setGravity", align.gravity)
    backdrop(this, fade(wordsBelow = after))
    art(this, fit)
    words(this, fit, align, fit.width - 2 * PADDING)
    rows(this, shown, after, fit)
}

private fun WidgetDrawing.player(fit: WidgetFit) = withBackground(R.layout.widget_player, fit).apply {
    val shown = shown(fit)
    val after = wordsAfter(shown)
    backdrop(this, fade())
    art(this, fit)
    val spare = px(fit.height - 2 * PADDING - rowsHeight(buttonRows(fit)) - fit.art)
    setViewPadding(R.id.widget_top, 0, if (after) spare else 0, 0, if (after) 0 else spare)
    words(this, fit, WordsAlign.Middle, fit.width - 2 * PADDING - fit.art - ART_TO_WORDS)
    rows(this, shown, after, fit)
}

private fun WidgetDrawing.bar(fit: WidgetFit) = withBackground(R.layout.widget_bar, fit).apply {
    val shown = shown(fit)
    val after = wordsAfter(shown)
    val cell = minOf(fit.height - 2 * PADDING, CELL_HEIGHT)
    val target = target(cell, fit.height)
    val upright = px((fit.height - 2 * REACH - target) / 2)
    val gap = px(WORDS_TO_CELLS - GAP / 2)
    setViewPadding(R.id.widget_cells_start, 0, upright, gap, upright)
    setViewPadding(R.id.widget_cells_end, 0, upright, 0, upright)
    val toWords = if (fit.art > 0f) ART_TO_WORDS else 0f
    setViewPadding(R.id.widget_words_box, px(toWords), 0, if (shown.isEmpty() || after) 0 else gap, 0)
    val cellsWidth = if (shown.isEmpty()) 0f else shown.size * BAR_CELL - GAP + WORDS_TO_CELLS
    backdrop(this, fade(wordsAtEnd = after))
    art(this, fit)
    words(this, fit, WordsAlign.Middle, fit.width - 2 * PADDING - fit.art - toWords - cellsWidth)
    val row = cellsPlace(this, shown, after)
    for (button in shown) {
        addView(row, buttonCell(button, R.layout.widget_cell_bar, inset = px((target - cell) / 2), fit))
    }
}

private fun WidgetDrawing.pad(fit: WidgetFit) = withBackground(R.layout.widget_pad, fit).apply {
    val shown = shown(fit)
    val rows = buttonRows(fit)
    val target = target(fit.cell, fit.height)
    val upright = px((fit.height - rows * (target + GAP)) / 2)
    setViewPadding(R.id.widget_pad, side, upright, side, upright)
    backdrop(this, fade())
    removeAllViews(R.id.widget_pad)
    for (row in shown.chunked(fit.columns)) {
        val inset = px((target - fit.cell) / 2)
        addView(R.id.widget_pad, buttonRow(R.layout.widget_pad_row, R.id.widget_pad_row, row, inset, fit))
    }
}

private fun WidgetDrawing.tile(fit: WidgetFit): RemoteViews {
    val button = shown(fit).firstOrNull()
    val side = px(minOf(fit.width, fit.height))
    val picture = when (button?.value?.button) {
        null -> pictures.art[side]
        WidgetButton.PlayItem -> pictures.tiles[side]
        else -> null
    }
    val dots = pictures.dots[side].takeIf { button == null }
    return withBackground(R.layout.widget_tile, fit, clear = picture != null).apply {
        val covered = showsCover(this, R.id.widget_face, R.id.widget_face_night, side, picture, dots)
        backdrop(this, fade(), hidden = covered)
        shows(R.id.widget_tile_cell, !covered)
        if (!covered) {
            val shades = setup.cells != WidgetCells.None
            styleButton(this, button?.value?.button, R.id.widget_tile_cell, R.id.widget_tile_glyph, shades)
        }
        if (button != null) {
            setContentDescription(android.R.id.background, button.value.label(context, content))
            if (taps) setOnClickPendingIntent(android.R.id.background, press(button))
        } else if (nowPlaying) {
            setContentDescription(android.R.id.background, context.getString(R.string.open_now_playing))
        }
    }
}

private val WidgetDrawing.side: Int get() = px(if (setup.cells == WidgetCells.None) REACH else PADDING - GAP / 2)

private fun WidgetDrawing.wordsAfter(shown: List<IndexedSlot>) =
    setup.words == WidgetWordsPosition.After && shown.isNotEmpty()

private fun WidgetDrawing.fade(wordsAtEnd: Boolean = false, wordsBelow: Boolean = false) =
    WidgetFade(fromRight = rightToLeft != wordsAtEnd, fromBottom = wordsBelow)

private fun WidgetDrawing.withBackground(@LayoutRes layout: Int, fit: WidgetFit, clear: Boolean = false) =
    views(layout).apply {
        val drawable = when {
            clear -> R.drawable.widget_background_clear
            radius != null -> background.square
            else -> background.rounded
        }
        setInt(android.R.id.background, "setBackgroundResource", drawable)
        backgroundColor(android.R.id.background, ink?.ground.takeUnless { clear })
        corners(android.R.id.background, radius, fit)
        setContentDescription(android.R.id.background, content.summary(context))
        // Now Playing only while the speaker plays and is the one Amsel shows; else Amsel opens where music is chosen.
        val opens = open(context, DeepLink.NowPlaying.takeIf { nowPlaying })
        if (taps) setOnClickPendingIntent(android.R.id.background, opens)
    }

private fun WidgetDrawing.words(views: RemoteViews, fit: WidgetFit, align: WordsAlign, width: Float) {
    views.removeAllViews(R.id.widget_words_box)
    words(fit.words, fit.size, align, width)?.let { views.addView(R.id.widget_words_box, it) }
}

private fun WidgetDrawing.rows(views: RemoteViews, shown: List<IndexedSlot>, after: Boolean, fit: WidgetFit) {
    val rows = cellsPlace(views, shown, after)
    views.setViewPadding(rows, side, 0, side, 0)
    for ((i, row) in shown.chunked(fit.columns.coerceAtLeast(1)).withIndex()) {
        if (i > 0) views.addView(rows, views(R.layout.widget_cells_gap))
        views.addView(rows, buttonRow(R.layout.widget_cells_row, R.id.widget_cells_row, row, inset = 0, fit))
    }
}

private fun cellsPlace(views: RemoteViews, shown: List<IndexedSlot>, wordsAfter: Boolean): Int {
    val place = if (wordsAfter) R.id.widget_cells_start else R.id.widget_cells_end
    for (id in listOf(R.id.widget_cells_start, R.id.widget_cells_end)) {
        views.removeAllViews(id)
        views.shows(id, id == place && shown.isNotEmpty())
    }
    return place
}
