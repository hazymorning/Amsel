package io.github.hazymorning.amsel.widget

import android.text.format.DateUtils
import android.view.Gravity
import android.widget.RemoteViews
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.SECOND_MS
import io.github.hazymorning.amsel.ui.components.weighted
import io.github.hazymorning.amsel.widget.WidgetSizes.LEAD

internal enum class WordsAlign(val gravity: Int, val reachAbove: Float, val reachBelow: Float) {
    Top(Gravity.TOP, LEAD, 0f),
    Bottom(Gravity.BOTTOM, 0f, LEAD),
    Middle(Gravity.CENTER_VERTICAL, LEAD / 2, LEAD / 2),
}

internal fun WidgetDrawing.words(shown: WidgetWords, size: WordSize, align: WordsAlign, width: Float): RemoteViews? {
    if (shown == WidgetWords.None) return null
    val text = text.sized(size)
    val resting = content.resting
    val words = if (resting) REST.copy(subtitle = shown.subtitle || shown.speaker) else shown
    val title = if (resting) context.getString(R.string.app_name) else content.title.orEmpty()
    val subtitle = when {
        !words.subtitle -> null
        resting -> content.restLine(context)
        else -> content.failure ?: content.subtitle
    }
    return views(size.layout).apply {
        shows(R.id.widget_speaker_row, words.speaker)
        speakerRow(this, text, content.failure.takeUnless { resting || words.subtitle }, width)
        line(this, R.id.widget_title, title, colors.words, ink?.words)
        setInt(R.id.widget_title, "setMaxLines", words.titleLines)
        line(this, R.id.widget_subtitle, subtitle, colors.quiet, ink?.quiet)
        time(this, words.time)

        val above = text.wordsTop(words)
        val below = text.descent(if (subtitle != null || words.time) WidgetLine.Subtitle else WidgetLine.Title)
        val (top, bottom) = when (align) {
            WordsAlign.Top -> LEAD - above to 0f
            WordsAlign.Bottom -> LEAD - above to LEAD - below
            WordsAlign.Middle -> below - above to above - below
        }
        setViewPadding(R.id.widget_words, 0, px(top), 0, px(bottom))
        val titleStart = text.sideBearing(title, WidgetLine.Title)
        val titleTop = if (words.speaker) size.speakerToTitle else 0f
        setViewPadding(R.id.widget_title, px(LEAD - titleStart), px(titleTop), px(LEAD), 0)
        val subtitleStart = subtitle?.let { text.sideBearing(it, WidgetLine.Subtitle) } ?: 0f
        val gap = px(WidgetSizes.TITLE_TO_SUBTITLE)
        setViewPadding(R.id.widget_subtitle, px(LEAD - subtitleStart), gap, px(LEAD), 0)
        val timeStart = text.sideBearing("0", WidgetLine.Subtitle)
        for (view in listOf(R.id.widget_time, R.id.widget_time_still)) {
            setViewPadding(view, px(LEAD - timeStart), gap, px(LEAD), 0)
        }
    }
}

/** A failure takes the speaker's place where there is no line for it below the title. */
private fun WidgetDrawing.speakerRow(views: RemoteViews, text: WidgetTextMetrics, failure: String?, width: Float) =
    with(views) {
        val name = failure ?: content.speaker.ifBlank { context.getString(R.string.app_name) }
        val level = if (failure == null) content.volume?.let(::level) else null
        val (glyphStart, glyphEnd) = text.sides(R.drawable.ic_speaker)
        val nameStart = text.sideBearing(name, WidgetLine.Speaker)
        val levelEnd = level?.let { text.endBearing(it, WidgetLine.Speaker) } ?: 0f
        val gap = text.speakerGlyph * GLYPH_GAP
        val toName = gap - glyphEnd - nameStart
        val toLevel = level?.let {
            gap - text.sides(R.drawable.ic_volume).second - text.sideBearing(it, WidgetLine.Speaker)
        } ?: 0f
        val nameWidth = text.speakerGlyph - glyphStart + toName + text.width(name, WidgetLine.Speaker)
        val levelWidth = level?.let {
            text.dp(LEVEL_GAP * text.size.scale) + text.speakerGlyph + toLevel + text.width(it, WidgetLine.Speaker) -
                levelEnd
        } ?: 0f
        val glyph = failure == null && (level == null || nameWidth + levelWidth <= width)

        line(this, R.id.widget_speaker, name, colors.words, ink?.words)
        line(this, R.id.widget_level, level, colors.words, ink?.words)
        shows(R.id.widget_speaker_glyph, glyph)
        setImageViewResource(R.id.widget_speaker_glyph, weighted(R.drawable.ic_speaker, text.speakerGlyph.dp))
        glyphColor(context, R.id.widget_speaker_glyph, colors.glyph, ink?.play)
        shows(R.id.widget_level_glyph, level != null)
        setImageViewResource(R.id.widget_level_glyph, weighted(R.drawable.ic_volume, text.speakerGlyph.dp))
        glyphColor(context, R.id.widget_level_glyph, colors.glyph, ink?.words)
        val start = if (glyph) glyphStart else nameStart
        setViewPadding(R.id.widget_speaker_row, px(LEAD - start), 0, px(LEAD - levelEnd), 0)
        setViewPadding(R.id.widget_speaker, if (glyph) px(toName) else 0, 0, 0, 0)
        setViewPadding(R.id.widget_level, px(toLevel), 0, 0, 0)
    }

private fun WidgetDrawing.line(views: RemoteViews, view: Int, text: String?, color: Int, ink: DayNightColor?) {
    views.shows(view, text != null)
    views.setTextViewText(view, text.orEmpty())
    views.textColor(context, view, color, ink)
}

private fun WidgetDrawing.time(views: RemoteViews, shown: Boolean) = with(views) {
    val clock = content.clockMs
    shows(R.id.widget_time, shown && clock != null)
    shows(R.id.widget_time_still, shown && clock == null)
    if (!shown) return@with
    textColor(context, R.id.widget_time, colors.quiet, ink?.quiet)
    textColor(context, R.id.widget_time_still, colors.quiet, ink?.quiet)
    val format = if (content.spoken) {
        context.getString(R.string.time_left, "%s")
    } else {
        "%s / " + DateUtils.formatElapsedTime(content.durationMs / SECOND_MS)
    }
    if (clock == null) {
        val rest = DateUtils.formatElapsedTime((content.restMs ?: 0) / SECOND_MS)
        setTextViewText(R.id.widget_time_still, format.replace("%s", rest))
    } else {
        setChronometer(R.id.widget_time, clock, format, true)
        setChronometerCountDown(R.id.widget_time, content.spoken)
    }
}

private fun WidgetDrawing.level(volume: Int): String =
    if (volume == 0) context.getString(R.string.player_volume_still) else volume.toString()

private val WordSize.layout: Int
    get() = when (this) {
        WordSize.Small -> R.layout.widget_words_small
        WordSize.Regular -> R.layout.widget_words
        WordSize.Large -> R.layout.widget_words_large
    }

private const val GLYPH_GAP = 0.45f

private const val LEVEL_GAP = 8f
