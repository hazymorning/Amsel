package io.github.hazymorning.amsel.widget

import android.content.Context
import android.view.Gravity
import android.widget.RemoteViews
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.widget.WidgetSizes.LEAD
import io.github.hazymorning.amsel.widget.WidgetSizes.PADDING
import io.github.hazymorning.amsel.widget.WidgetSizes.TWO_CELLS

/**
 * A resting widget (widget_rest.xml): "Amsel" and the reason at the top start, in the middle of a single
 * row, and the blackbird standing on the bottom edge at the end, as large as the words leave it.
 */
internal class WidgetRestViews(
    private val context: Context,
    private val type: WidgetTextMetrics,
    private val look: WidgetContent,
    private val tone: WidgetColors,
    private val ink: WidgetInk?,
    private val words: WidgetWordsViews,
    /** The style sheet can leave the bird out ([WidgetCss.showsBird]). */
    private val showsBird: Boolean,
    private val px: (Float) -> Int,
) {
    private val reason = restLine(context, look)

    fun fill(views: RemoteViews, fit: WidgetFit) = with(views) {
        val inner = fit.width - 2 * PADDING
        val row = fit.height < TWO_CELLS
        // In a row the words leave room beside them for the smallest bird, where it shows.
        val across = if (row && showsBird) inner - GAP - LEAST * RATIO else inner
        val said = if (fit.words == WidgetWords.None) null else said(fit, across, row)
        val wide = said?.let { wide(it, across).coerceAtMost(inner) } ?: 0f
        val bird = if (showsBird) bird(fit, inner, row, said, wide) else 0f
        val end = if (row && bird > 0f) PADDING + bird * RATIO + GAP else PADDING
        // As a card's and a line's words: the visible edge, not the box, meets the frame (WidgetDrawing.column).
        val top = if (row) PADDING - LEAD / 2 else PADDING - LEAD
        val bottom = if (row) PADDING - LEAD / 2 else PADDING
        setViewPadding(R.id.widget_body, px(PADDING), px(top), px(end), px(bottom))
        setInt(R.id.widget_body, "setGravity", if (row) Gravity.CENTER_VERTICAL else Gravity.TOP)
        removeAllViews(R.id.widget_words_box)
        if (said != null) {
            val align = if (row) WordsAlign.Middle else WordsAlign.Top
            words.views(said.words, said.size, align, fit.width - PADDING - end)?.let {
                it.setInt(R.id.widget_subtitle, "setMaxLines", said.lines.coerceAtLeast(1))
                addView(R.id.widget_words_box, it)
            }
        }
        shows(R.id.widget_bird, bird > 0f)
        setInt(R.id.widget_bird, "setMaxHeight", px(bird))
        glyphColor(context, R.id.widget_bird, tone.quiet, ink?.bird)
    }

    /** "Amsel" at [size] and [lines] of the reason under it. */
    private data class Said(val size: WordSize, val lines: Int) {
        val words get() = REST.copy(subtitle = lines > 0)
    }

    /**
     * The largest words that fit: the reason whole on one line, else on two above a row, else cut short on
     * two in the smallest type, and only then left out.
     */
    private fun said(fit: WidgetFit, across: Float, row: Boolean): Said? {
        // Centred words are placed by their ink, which leaves LEAD of their box free (as WidgetFit's said()).
        val room = fit.height - 2 * PADDING + if (row) LEAD else 0f
        val sizes = if (row) listOf(WordSize.Regular, WordSize.Small) else WordSize.entries.reversed()
        val lines = if (row) listOf(1, 0) else listOf(1, REASON_LINES, 0)
        val choices = lines.flatMap { n -> sizes.map { Said(it, n) } }.filter { needs(it) <= room + EPSILON }
        val whole = choices.filter { wide(it, across) <= across + EPSILON }
        return whole.firstOrNull { it.lines > 0 }
            ?: choices.lastOrNull { it.lines == REASON_LINES }
            ?: whole.firstOrNull()
            ?: choices.lastOrNull()
    }

    /** The words' visible width; a reason that wraps fills [across], and one that does not fit is endless. */
    private fun wide(said: Said, across: Float): Float {
        val text = type.sized(said.size)
        fun ink(line: String, kind: WidgetLine) = text.width(line, kind) - text.sideBearing(line, kind)
        val title = ink(context.getString(R.string.app_name), WidgetLine.Title)
        return when {
            said.lines == 0 -> title
            said.lines == 1 -> maxOf(title, ink(reason, WidgetLine.Subtitle))
            text.lines(reason, WidgetLine.Subtitle, across, REASON_LINES + 1) <= REASON_LINES -> maxOf(title, across)
            else -> Float.POSITIVE_INFINITY
        }
    }

    private fun needs(said: Said): Float {
        val wrapped = (said.lines - 1).coerceAtLeast(0) * type.type.scaled(said.size.scale).subtitle
        return said.words.needs(type.type, said.size) + wrapped
    }

    /** The bird's height in dp; 0 where it would be smaller than [LEAST]. */
    private fun bird(fit: WidgetFit, inner: Float, row: Boolean, said: Said?, wide: Float): Float {
        // In a row its beak meets the frame's top; above a row its height follows the widget's.
        var bird = minOf(if (row) fit.height - PADDING else minOf(fit.height * SHARE, MOST), inner / RATIO)
        if (said != null) {
            if (row) {
                bird = minOf(bird, (inner - wide - GAP) / RATIO)
            } else if (fit.width - PADDING - bird * RATIO < PADDING + wide + GAP) {
                bird = minOf(bird, fit.height - PADDING - needs(said) - GAP)
            }
        }
        return bird.takeIf { it >= LEAST } ?: 0f
    }

    private companion object {
        /** widget_bird.xml's width to its height. */
        const val RATIO = 35.5f / 48f

        /** Of the widget's height, where the words stand above the bird. */
        const val SHARE = 0.5f
        const val MOST = 160f
        const val LEAST = 32f

        /** Between the words and the bird. */
        const val GAP = 12f
        const val REASON_LINES = 2
        const val EPSILON = 0.01f
    }
}
