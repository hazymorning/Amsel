package io.github.hazymorning.amsel.widget

import android.content.Context
import android.content.res.Configuration
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.navigation.DeepLink
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import io.github.hazymorning.amsel.widget.WidgetSizes.ART_TO_WORDS
import io.github.hazymorning.amsel.widget.WidgetSizes.BAR_CELL
import io.github.hazymorning.amsel.widget.WidgetSizes.CELL_HEIGHT
import io.github.hazymorning.amsel.widget.WidgetSizes.GAP
import io.github.hazymorning.amsel.widget.WidgetSizes.LEAD
import io.github.hazymorning.amsel.widget.WidgetSizes.PADDING
import io.github.hazymorning.amsel.widget.WidgetSizes.REACH
import io.github.hazymorning.amsel.widget.WidgetSizes.WORDS_TO_CELLS
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Sets every view a form uses, each time: a launcher can reapply onto views that keep their earlier state. */
internal class WidgetDrawing(
    private val context: Context,
    private val text: WidgetTextMetrics,
    private val slots: WidgetSlots,
    private val id: Int,
    private val setup: WidgetSetup,
    private val look: WidgetContent,
    private val pictures: WidgetBitmaps,
    clearInk: Boolean,
    private val taps: Boolean,
    theme: ThemeMode,
) {
    private val playing = !look.resting
    private val configuration = context.resources.configuration
    private val pick = DayOrNight(
        theme,
        nightNow = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )
    private val ground = WidgetBackground.of(setup.style, pictures.scheme.takeIf { playing }, clearInk, theme, pick)
    private val tone = ground.tone
    private val ink = ground.ink
    private val fades = setup.style == WidgetStyle.Fade
    private val density = context.resources.displayMetrics.density
    private val rtl = configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    private val cells = WidgetCellsViews(context, text, slots, id, setup, look, pictures, tone, ink, taps, ::px)
    private val words = WidgetWordsViews(context, text, look, tone, ink, ::px)
    private val rest = WidgetRestViews(context, text, look, tone, ink, words, ::px)

    /** Bare buttons draw no cell, so their row may reach into the frame. */
    private val side = if (setup.cells == WidgetCells.None) REACH else PADDING - GAP / 2

    fun views(fit: WidgetFit): RemoteViews = when (fit.form) {
        WidgetForm.Tile -> tile(fit)
        WidgetForm.Pad -> pad(fit)
        WidgetForm.Line, WidgetForm.Card, WidgetForm.Poster -> column(fit)
        WidgetForm.Bar -> bar(fit)
        WidgetForm.Player -> player(fit)
        WidgetForm.Rest -> grounded(R.layout.widget_rest).apply { rest.fill(this, fit) }
    }

    private fun after(shown: List<IndexedSlot>) = setup.words == WidgetWordsPosition.After && shown.isNotEmpty()

    private fun column(fit: WidgetFit) = grounded(R.layout.widget_column).apply {
        val shown = cells.shown(fit)
        val after = after(shown)
        val poster = fit.form == WidgetForm.Poster
        val align = when {
            fit.form == WidgetForm.Line -> WordsAlign.Middle
            after -> WordsAlign.Bottom
            else -> WordsAlign.Top
        }
        // The text's visible edge, not its box, meets the frame: the box reaches LEAD past it on the aligned
        // side, LEAD / 2 above and below when centred. A poster's cover meets the frame itself.
        val top = when {
            align == WordsAlign.Top && !poster -> PADDING - LEAD
            align == WordsAlign.Middle -> PADDING - LEAD / 2
            else -> PADDING
        }
        val bottom = when (align) {
            WordsAlign.Bottom -> PADDING - LEAD
            WordsAlign.Middle -> PADDING - LEAD / 2
            else -> PADDING
        }
        setViewPadding(R.id.widget_body, px(PADDING), px(top), px(PADDING), px(bottom))
        val gap = if (shown.isEmpty()) 0 else px(WORDS_TO_CELLS)
        setViewPadding(R.id.widget_part, 0, if (after) gap else 0, 0, if (after) 0 else gap)
        setInt(R.id.widget_part, "setGravity", align.gravity)
        val full = fit.width - 2 * PADDING
        // Across a line or a wide card Fade's words keep to its colour, so the far side shows the cover.
        val across = fades && (fit.form == WidgetForm.Line || fit.width >= fit.height * WidgetFade.ACROSS_FROM)
        val width = if (across) minOf(full, fit.width * WidgetFade.WORDS_SHARE - PADDING) else full
        val spare = px(full - width)
        setViewPadding(R.id.widget_words_box, if (rtl) spare else 0, 0, if (rtl) 0 else spare, 0)
        backdrop(if (across) WidgetFade(false, rtl, WidgetFade.WORDS_SHARE, WidgetFade.EASE) else down(fit, after))
        shows(R.id.widget_art_box, poster)
        if (poster) art(fit, cap = false)
        words(fit, align, width)
        cellRows(shown, after, fit)
    }

    /** Down a card from its words, solid until just past them; where nothing is said, up from the foot. */
    private fun down(fit: WidgetFit, after: Boolean): WidgetFade {
        if (fit.words == WidgetWords.None) return WidgetFade.Rising
        val solid = (PADDING + fit.words.needs(text.type, fit.size) + WORDS_TO_CELLS / 2) / fit.height
        return WidgetFade(vertical = true, fromEnd = after, solid = solid, fade = minOf(WidgetFade.EASE, 1 - solid))
    }

    private fun player(fit: WidgetFit) = grounded(R.layout.widget_player).apply {
        val shown = cells.shown(fit)
        val after = after(shown)
        backdrop(fade = null)
        art(fit, cap = true)
        val spare = px(fit.height - 2 * PADDING - rowsHeight(buttonRows(fit)) - fit.art)
        setViewPadding(R.id.widget_top, 0, if (after) spare else 0, 0, if (after) 0 else spare)
        words(fit, WordsAlign.Middle, fit.width - 2 * PADDING - fit.art - ART_TO_WORDS)
        cellRows(shown, after, fit)
    }

    private fun bar(fit: WidgetFit) = grounded(R.layout.widget_bar).apply {
        val shown = cells.shown(fit)
        val after = after(shown)
        art(fit, cap = false)
        val cell = minOf(fit.height - 2 * PADDING, CELL_HEIGHT)
        val target = target(cell, fit.height)
        // The rows span to REACH from the top and bottom edges (widget_bar.xml); this centres the targets.
        val upright = px((fit.height - 2 * REACH - target) / 2)
        // WORDS_TO_CELLS from the cells, less the half GAP their targets reach past them.
        val gap = px(WORDS_TO_CELLS - GAP / 2)
        setViewPadding(R.id.widget_cells_start, 0, upright, gap, upright)
        setViewPadding(R.id.widget_cells_end, 0, upright, 0, upright)
        val toWords = if (playing && fit.art > 0f) ART_TO_WORDS else 0f
        setViewPadding(R.id.widget_words_box, px(toWords), 0, if (shown.isEmpty() || after) 0 else gap, 0)
        val cellsWidth = if (shown.isEmpty()) 0f else shown.size * BAR_CELL - GAP + WORDS_TO_CELLS
        val wordsWidth = fit.width - 2 * PADDING - fit.art - toWords - cellsWidth
        val solid = (PADDING + wordsWidth + WORDS_TO_CELLS / 2) / fit.width
        backdrop(WidgetFade(vertical = false, fromEnd = rtl != after, solid, minOf(WidgetFade.EASE, 1 - solid)))
        words(fit, WordsAlign.Middle, wordsWidth)
        val (row, other) = rowsBy(after)
        clear(other)
        shows(row, shown.isNotEmpty())
        cells.row(this, row, shown, R.layout.widget_cell_bar, inset = px((target - cell) / 2), cellSizePx(fit))
    }

    private fun pad(fit: WidgetFit) = grounded(R.layout.widget_pad).apply {
        val shown = cells.shown(fit)
        val rows = ceil(shown.size.toFloat() / fit.columns).toInt()
        val target = target(fit.cell, fit.height)
        // Each row pads its targets by GAP / 2 above and below (widget_pad_row.xml).
        val upright = px((fit.height - rows * (target + GAP)) / 2)
        setViewPadding(R.id.widget_pad, px(side), upright, px(side), upright)
        backdrop(WidgetFade.Rising)
        cells.pad(this, R.id.widget_pad, shown, fit.columns, inset = px((target - fit.cell) / 2), cellSizePx(fit))
    }

    private fun grounded(@LayoutRes layout: Int) = RemoteViews(context.packageName, layout).apply { ground() }

    private fun RemoteViews.ground(clear: Boolean = false) {
        val background = if (clear) R.drawable.widget_background_clear else ground.background
        setInt(android.R.id.background, "setBackgroundResource", background)
        paper(android.R.id.background, ink?.ground.takeUnless { clear })
        setContentDescription(android.R.id.background, slots.summary(look))
        // At rest it opens Amsel where music is chosen, and nothing opens later unasked.
        if (taps) {
            setOnClickPendingIntent(android.R.id.background, open(context, DeepLink.NowPlaying.takeIf { playing }))
        }
    }

    private fun RemoteViews.words(fit: WidgetFit, align: WordsAlign, width: Float) {
        removeAllViews(R.id.widget_words_box)
        words.views(fit.words, fit.size, align, width)?.let { addView(R.id.widget_words_box, it) }
    }

    private fun RemoteViews.cellRows(shown: List<IndexedSlot>, after: Boolean, fit: WidgetFit) {
        val (rows, other) = rowsBy(after)
        clear(other)
        shows(rows, shown.isNotEmpty())
        setViewPadding(rows, px(side), 0, px(side), 0)
        cells.rows(this, rows, shown, fit.columns, cellSizePx(fit))
    }

    private fun cellSizePx(fit: WidgetFit): CellSize? =
        cellSize(fit, setup.cells == WidgetCells.None)?.let { (width, height) -> px(width) to px(height) }

    private fun rowsBy(after: Boolean): Pair<Int, Int> {
        val (start, end) = R.id.widget_cells_start to R.id.widget_cells_end
        return if (after) start to end else end to start
    }

    private fun RemoteViews.clear(place: Int) {
        removeAllViews(place)
        shows(place, false)
    }

    /** Fade's cover under its colour, laid by [fade] from the words; Glow's field, by day and at night. */
    private fun RemoteViews.backdrop(fade: WidgetFade?, hidden: Boolean = false) {
        val cover = pictures.backdrop?.takeIf { playing && !hidden && fades }
        val glow = pictures.glow?.takeIf { playing && !hidden }
        shows(R.id.widget_backdrop_cover, cover != null || glow != null)
        shows(R.id.widget_backdrop_scrim, cover != null && fade != null)
        glow?.let { pick.both(it.day, it.night).let { (day, night) -> image(R.id.widget_backdrop_cover, day, night) } }
        if (cover == null) return
        setImageViewBitmap(R.id.widget_backdrop_cover, cover)
        fade ?: return
        setImageViewBitmap(R.id.widget_backdrop_scrim, fade.strip())
        glyphColor(context, R.id.widget_backdrop_scrim, tone.cellColor, ink?.ground)
    }

    /** [cap]: a player's cover is limited to ART_SHARE of the width, so a tall player keeps space for the text. */
    private fun RemoteViews.art(fit: WidgetFit, cap: Boolean) {
        // A resting widget's start buttons stand beside no empty cover; a bar without one gives its room to the words.
        shows(R.id.widget_art_box, playing && fit.art > 0f)
        if (!playing || fit.art <= 0f) return
        val side = px(fit.art)
        val dotted = pictures.dots[side]
        val picture = pictures.art[side]
        val blank = pictures.blanks[side]
        val shown = dotted != null || picture != null
        shows(R.id.widget_art, shown)
        shows(R.id.widget_art_night, picture != null && blank != null)
        shows(R.id.widget_art_blank, !shown)
        when {
            dotted != null -> pick.both(dotted.day, dotted.night).let { (day, night) ->
                image(R.id.widget_art, day, night)
            }

            picture != null -> {
                setImageViewBitmap(R.id.widget_art, picture)
                blank?.let { setImageViewBitmap(R.id.widget_art_night, it) }
            }

            else -> {
                blank?.let { setImageViewBitmap(R.id.widget_art_blank, it) }
                glyphColor(context, R.id.widget_art_blank, tone.cellColor, ink?.cell)
            }
        }
        val most = if (cap) px((fit.width - 2 * PADDING) * WidgetSizes.ART_SHARE) else Int.MAX_VALUE
        for (view in listOf(R.id.widget_art, R.id.widget_art_night, R.id.widget_art_blank)) {
            setInt(view, "setMaxWidth", most)
        }
        val large = fit.art >= LARGE_GLYPH_FROM
        val glyphView = if (large) R.id.widget_art_glyph_large else R.id.widget_art_glyph
        shows(R.id.widget_art_glyph, !shown && !large)
        shows(R.id.widget_art_glyph_large, !shown && large)
        if (!shown) {
            glyphColor(context, glyphView, tone.quiet, ink?.quiet)
            val size = if (large) LARGE_GLYPH else WidgetSizes.GLYPH
            setImageViewResource(glyphView, text.cut(R.drawable.ic_track, size))
            centre(glyphView, text.glyph(R.drawable.ic_track, size), ART_GLYPH_ROOM, ::px)
        }
    }

    private fun tile(fit: WidgetFit) = RemoteViews(context.packageName, R.layout.widget_tile).apply {
        val first = setup.shown(look, 1).firstOrNull()
        val slot = first?.value?.takeIf { fit.buttons > 0 }
        val side = px(minOf(fit.width, fit.height))
        val face = when {
            slot?.button == WidgetButton.PlayItem -> pictures.tiles[side]
            slot == null && playing -> pictures.art[side]
            else -> null
        }
        // A dotted cover lies on the look's ground, which shows between its dots.
        val dotted = pictures.dots[side]?.takeIf { slot == null && playing }
        val night = pictures.blanks[side]?.takeIf { face != null }
        ground(clear = face != null)
        backdrop(WidgetFade.Rising, hidden = face != null || dotted != null)
        shows(R.id.widget_face, face != null || dotted != null)
        shows(R.id.widget_face_night, night != null)
        shows(R.id.widget_tile_cell, face == null && dotted == null)
        when {
            dotted != null -> pick.both(dotted.day, dotted.night).let { (day, night) ->
                image(R.id.widget_face, day, night)
            }

            face != null -> {
                setImageViewBitmap(R.id.widget_face, face)
                night?.let { setImageViewBitmap(R.id.widget_face_night, it) }
            }

            else -> cells.tileCell(this, slot)
        }
        val says = if (slot == null) context.getString(R.string.open_now_playing) else slots.label(slot, look)
        setContentDescription(android.R.id.background, says)
        if (!taps) return@apply
        val press = if (slot == null) open(context, DeepLink.NowPlaying) else cells.press(first.index, slot)
        setOnClickPendingIntent(android.R.id.background, press)
    }

    private fun px(dp: Float): Int = (dp * density).roundToInt().coerceAtLeast(0)

    private companion object {
        const val LARGE_GLYPH_FROM = 128f
        const val LARGE_GLYPH = 32f

        /** The padding of the empty cover's glyph views in widget_art.xml and widget_column.xml. */
        const val ART_GLYPH_ROOM = 4f
    }
}

private val WordsAlign.gravity: Int
    get() = when (this) {
        WordsAlign.Top -> Gravity.TOP
        WordsAlign.Bottom -> Gravity.BOTTOM
        WordsAlign.Middle -> Gravity.CENTER_VERTICAL
    }
