package io.github.hazymorning.amsel.widget

import android.widget.RemoteViews
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.widget.WidgetSizes.LEAD
import io.github.hazymorning.amsel.widget.WidgetSizes.PADDING
import io.github.hazymorning.amsel.widget.WidgetSizes.TWO_CELLS

internal fun WidgetDrawing.rest(views: RemoteViews, fit: WidgetFit) = with(views) {
    val row = fit.height < TWO_CELLS
    val inner = fit.width - 2 * PADDING
    val across = if (row && showsBird) inner - BIRD_GAP - LEAST_BIRD * BIRD_RATIO else inner
    val lines = if (fit.words == WidgetWords.None) null else restLines(fit, across, row)
    val wide = lines?.let { width(it, across).coerceAtMost(inner) } ?: 0f
    val bird = if (showsBird) birdHeight(fit, inner, row, lines, wide) else 0f
    val end = if (row && bird > 0f) PADDING + bird * BIRD_RATIO + BIRD_GAP else PADDING
    val align = if (row) WordsAlign.Middle else WordsAlign.Top
    setViewPadding(
        R.id.widget_body,
        px(PADDING),
        px(PADDING - align.reachAbove),
        px(end),
        px(PADDING - align.reachBelow),
    )
    setInt(R.id.widget_body, "setGravity", align.gravity)
    removeAllViews(R.id.widget_words_box)
    if (lines != null) {
        words(lines.words, lines.size, align, fit.width - PADDING - end)?.let {
            it.setInt(R.id.widget_subtitle, "setMaxLines", lines.reasonLines.coerceAtLeast(1))
            addView(R.id.widget_words_box, it)
        }
    }
    shows(R.id.widget_bird, bird > 0f)
    setInt(R.id.widget_bird, "setMaxHeight", px(bird))
    glyphColor(context, R.id.widget_bird, colors.quiet, ink?.bird)
}

private data class RestLines(val size: WordSize, val reasonLines: Int) {
    val words get() = REST.copy(subtitle = reasonLines > 0)
}

private fun WidgetDrawing.restLines(fit: WidgetFit, across: Float, row: Boolean): RestLines? {
    val room = fit.height - 2 * PADDING + if (row) LEAD else 0f
    val sizes = if (row) listOf(WordSize.Regular, WordSize.Small) else WordSize.entries.reversed()
    val reasons = if (row) listOf(1, 0) else listOf(1, MOST_REASON_LINES, 0)
    val choices = reasons.flatMap { n -> sizes.map { RestLines(it, n) } }.filter { height(it) <= room + EPSILON }
    val whole = choices.filter { width(it, across) <= across + EPSILON }
    return whole.firstOrNull { it.reasonLines > 0 }
        ?: choices.lastOrNull { it.reasonLines == MOST_REASON_LINES }
        ?: whole.firstOrNull()
        ?: choices.lastOrNull()
}

private fun WidgetDrawing.width(lines: RestLines, across: Float): Float {
    val text = text.sized(lines.size)
    val reason = content.restLine(context)
    fun drawn(line: String, kind: WidgetLine) = text.width(line, kind) - text.sideBearing(line, kind)
    fun wrapped() = text.lines(reason, WidgetLine.Subtitle, across, MOST_REASON_LINES + 1)
    val title = drawn(context.getString(R.string.app_name), WidgetLine.Title)
    return when {
        lines.reasonLines == 0 -> title
        lines.reasonLines == 1 -> maxOf(title, drawn(reason, WidgetLine.Subtitle))
        wrapped() <= MOST_REASON_LINES -> maxOf(title, across)
        else -> Float.POSITIVE_INFINITY
    }
}

private fun WidgetDrawing.height(lines: RestLines): Float {
    val wrapped = (lines.reasonLines - 1).coerceAtLeast(0) * text.type.scaled(lines.size.scale).subtitle
    return lines.words.needs(text.type, lines.size) + wrapped
}

private fun WidgetDrawing.birdHeight(
    fit: WidgetFit,
    inner: Float,
    row: Boolean,
    lines: RestLines?,
    wide: Float,
): Float {
    val high = if (row) fit.height - PADDING else minOf(fit.height * BIRD_SHARE, MOST_BIRD)
    val most = minOf(high, inner / BIRD_RATIO)
    val bird = when {
        lines == null -> most

        row -> minOf(most, (inner - wide - BIRD_GAP) / BIRD_RATIO)

        fit.width - PADDING - most * BIRD_RATIO < PADDING + wide + BIRD_GAP ->
            minOf(most, fit.height - PADDING - height(lines) - BIRD_GAP)

        else -> most
    }
    return bird.takeIf { it >= LEAST_BIRD } ?: 0f
}

private const val BIRD_RATIO = 35.5f / 48f

private const val BIRD_SHARE = 0.5f
private const val MOST_BIRD = 160f
private const val LEAST_BIRD = 32f

private const val BIRD_GAP = 12f
private const val MOST_REASON_LINES = 2
private const val EPSILON = 0.01f
