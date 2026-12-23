package io.github.hazymorning.amsel.widget

import androidx.compose.runtime.Immutable
import kotlin.math.floor

enum class WidgetForm {
    Tile,

    Pad,

    Line,

    Card,

    Bar,

    Player,

    Poster,

    Rest,
}

@Immutable
data class WidgetLineHeights(val speaker: Float = 16f, val title: Float = 20f, val subtitle: Float = 16f) {
    fun scaled(factor: Float) = WidgetLineHeights(speaker * factor, title * factor, subtitle * factor)
}

enum class WordSize(val scale: Float, val speakerToTitle: Float) {
    Small(0.875f, 4f),
    Regular(1f, 10f),
    Large(1.2f, 10f),
}

@Immutable
data class WidgetWords(val speaker: Boolean, val titleLines: Int, val subtitle: Boolean, val time: Boolean = false) {
    fun needs(type: WidgetLineHeights, size: WordSize = WordSize.Regular): Float {
        val set = type.scaled(size.scale)
        return (if (speaker) set.speaker + size.speakerToTitle else 0f) +
            set.title * titleLines +
            (if (subtitle) WidgetSizes.TITLE_TO_SUBTITLE + set.subtitle else 0f) +
            if (time) WidgetSizes.TITLE_TO_SUBTITLE + set.subtitle else 0f
    }

    companion object {
        val None = WidgetWords(speaker = false, titleLines = 0, subtitle = false)
    }
}

@Immutable
data class WidgetFit(
    val form: WidgetForm,
    val width: Float,
    val height: Float,
    val buttons: Int,
    val art: Float = 0f,
    val words: WidgetWords = WidgetWords.None,
    val size: WordSize = WordSize.Regular,
    val columns: Int = buttons,
    val cell: Float = WidgetSizes.CELL_HEIGHT,
)

/** In dp. */
object WidgetSizes {
    const val PADDING = 16f

    const val GAP = 4f

    const val REACH = 4f

    const val CELL_MIN = 48f

    const val CELL_HEIGHT = 56f

    const val BAR_CELL = 52f

    const val WORDS_TO_CELLS = 8f

    const val ART_TO_WORDS = 12f

    const val ART_SHARE = 0.5f

    const val WORDS_MIN = 80f

    const val GLYPH = 24f

    const val TITLE_TO_SUBTITLE = 4f

    const val LEAD = 6f

    const val TWO_CELLS = 110f

    const val WIDE = 300f

    const val ART_MIN = 48f
}

fun widgetFit(
    width: Float,
    height: Float,
    buttons: Int,
    type: WidgetLineHeights,
    time: Boolean,
    words: Boolean,
    bare: Boolean,
    cover: Boolean,
    keepsButtons: Boolean,
    resting: Boolean,
): WidgetFit {
    val s = WidgetSizes
    val oneRow = height < s.TWO_CELLS
    val wide = width >= s.WIDE
    val inner = width - 2 * s.PADDING
    val innerHeight = height - 2 * s.PADDING
    val across = cells(span(width, bare), buttons)
    val rows = rows(innerHeight, FLOOR.needs(type), across, buttons)
    val shown = minOf(buttons, across * rows)
    val aboveButtons = innerHeight - under(rows)
    val leastWords = s.WORDS_MIN * type.title / WidgetLineHeights().title
    val beside = minOf(aboveButtons, inner * s.ART_SHARE)
    fun fit(form: WidgetForm, art: Float = 0f) =
        WidgetFit(form, width, height, shown, art, columns = ceilDiv(shown, rows))
    return when {
        width < s.TWO_CELLS && oneRow -> WidgetFit(WidgetForm.Tile, width, height, buttons = minOf(1, buttons))

        // A narrow row has no space for text beside buttons: the buttons widgets keep the buttons, Now Playing what
        // plays.
        buttons > 0 && (!words || (oneRow && !wide && (keepsButtons || resting))) -> pad(width, height, buttons, bare)

        oneRow && (wide || cover) -> {
            val art = if (cover && inner - innerHeight - s.ART_TO_WORDS >= leastWords) innerHeight else 0f
            val room = inner - art - (if (art > 0f) s.ART_TO_WORDS else 0f) - leastWords - s.WORDS_TO_CELLS
            val fitting = floor((room + s.GAP + EPSILON) / s.BAR_CELL).toInt().coerceIn(0, buttons)
            WidgetFit(WidgetForm.Bar, width, height, if (wide) fitting else 0, art).withWords(innerHeight, type, time)
        }

        oneRow -> WidgetFit(WidgetForm.Line, width, height, buttons = 0).withWords(innerHeight, type, time)

        cover && !wide && width >= s.TWO_CELLS &&
            aboveButtons >= inner + s.ART_TO_WORDS + SPEAKER_AND_TITLE.needs(type) ->
            fit(WidgetForm.Poster, art = inner).withWords(aboveButtons - inner - s.ART_TO_WORDS, type, time)

        cover && (wide || (beside >= s.ART_MIN && inner - beside - s.ART_TO_WORDS >= leastWords)) ->
            fit(WidgetForm.Player, art = beside).withWords(beside, type, time)

        else -> fit(WidgetForm.Card).withWords(aboveButtons, type, time)
    }
}

fun restFit(width: Float, height: Float, words: Boolean): WidgetFit = WidgetFit(
    WidgetForm.Rest,
    width,
    height,
    buttons = 0,
    words = if (words && width >= WidgetSizes.TWO_CELLS) REST else WidgetWords.None,
)

internal val REST = WidgetWords(speaker = false, titleLines = 1, subtitle = true)

private fun rows(room: Float, floor: Float, across: Int, buttons: Int): Int {
    val wanted = ceilDiv(buttons, across)
    if (wanted == 0) return 0
    var rows = 1
    while (rows < wanted && room - under(rows + 1) >= floor - EPSILON) rows++
    return rows
}

internal fun buttonRows(fit: WidgetFit): Int = ceilDiv(fit.buttons, fit.columns)

private fun ceilDiv(count: Int, by: Int): Int = if (by == 0) 0 else (count + by - 1) / by

internal fun rowsHeight(rows: Int): Float =
    if (rows == 0) 0f else rows * WidgetSizes.CELL_HEIGHT + (rows - 1) * WidgetSizes.GAP

internal fun cellSize(fit: WidgetFit, bare: Boolean): Pair<Float, Float>? {
    val s = WidgetSizes
    if (fit.buttons == 0 || fit.columns == 0) return null
    return when (fit.form) {
        WidgetForm.Bar -> s.BAR_CELL - s.GAP to minOf(fit.height - 2 * s.PADDING, s.CELL_HEIGHT)

        WidgetForm.Pad -> span(fit.width, bare) / fit.columns - s.GAP to fit.cell

        WidgetForm.Card, WidgetForm.Player, WidgetForm.Poster ->
            span(fit.width, bare) / fit.columns - s.GAP to s.CELL_HEIGHT

        WidgetForm.Tile, WidgetForm.Line, WidgetForm.Rest -> null
    }
}

internal fun span(width: Float, bare: Boolean): Float =
    if (bare) width - 2 * WidgetSizes.REACH else width - 2 * WidgetSizes.PADDING + WidgetSizes.GAP

internal fun target(cell: Float, height: Float): Float =
    maxOf(cell, minOf(WidgetSizes.CELL_MIN, height - 2 * WidgetSizes.REACH))

internal fun cells(span: Float, wanted: Int): Int =
    floor((span + EPSILON) / WidgetSizes.CELL_MIN).toInt().coerceIn(0, wanted)

private fun pad(width: Float, height: Float, buttons: Int, bare: Boolean): WidgetFit {
    val s = WidgetSizes
    val row = span(width, bare)
    val across = cells(row, buttons).coerceAtLeast(1)
    val down = floor((height - 2 * s.PADDING + s.GAP + EPSILON) / (s.CELL_MIN + s.GAP)).toInt().coerceAtLeast(1)
    val shown = minOf(buttons, across * down)
    val rows = ceilDiv(shown, across)
    val columns = ceilDiv(shown, rows)
    val wide = row / columns - s.GAP
    val most = (height - 2 * s.PADDING - (rows - 1) * s.GAP) / rows
    val cell = minOf(most, maxOf(s.CELL_HEIGHT, wide))
    return WidgetFit(WidgetForm.Pad, width, height, shown, columns = columns, cell = cell)
}

private fun under(rows: Int): Float = if (rows == 0) 0f else rowsHeight(rows) + WidgetSizes.WORDS_TO_CELLS

private val SPEAKER_AND_TITLE = WidgetWords(speaker = true, titleLines = 1, subtitle = false)

private val FLOOR = WidgetWords(speaker = true, titleLines = 1, subtitle = true)
private val TITLE = WidgetWords(speaker = false, titleLines = 1, subtitle = false)

private fun WidgetFit.withWords(room: Float, type: WidgetLineHeights, time: Boolean): WidgetFit {
    val oneRow = form == WidgetForm.Line || form == WidgetForm.Bar
    val titleLines = if (buttons == 0 && form != WidgetForm.Poster) 3 else 2
    val lines = buildList {
        if (!oneRow) {
            for (most in titleLines downTo 2) {
                if (time) add(WidgetWords(speaker = true, titleLines = most, subtitle = true, time = true))
                add(WidgetWords(speaker = true, titleLines = most, subtitle = true))
            }
        }
        add(FLOOR)
        add(SPEAKER_AND_TITLE)
    }
    fun fits(words: WidgetWords, size: WordSize, spare: Float = 0f) = words.needs(type, size) <= room + spare + EPSILON
    val large = lines.firstOrNull { fits(it, WordSize.Large) }?.takeIf { it.titleLines > 1 && it.time == time }
    val regular = lines.firstOrNull { fits(it, WordSize.Regular) }
    val lead = if (oneRow || form == WidgetForm.Player) WidgetSizes.LEAD else 0f
    return when {
        large != null -> copy(words = large, size = WordSize.Large)
        regular != null -> copy(words = regular, size = WordSize.Regular)
        fits(SPEAKER_AND_TITLE, WordSize.Small, lead) -> copy(words = SPEAKER_AND_TITLE, size = WordSize.Small)
        fits(TITLE, WordSize.Regular) -> copy(words = TITLE, size = WordSize.Regular)
        fits(TITLE, WordSize.Small) -> copy(words = TITLE, size = WordSize.Small)
        else -> this
    }
}

private const val EPSILON = 0.01f
