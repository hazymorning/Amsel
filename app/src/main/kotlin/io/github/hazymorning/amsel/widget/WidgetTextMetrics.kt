package io.github.hazymorning.amsel.widget

import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.glyphBoundsOf
import io.github.hazymorning.amsel.ui.components.weighted

internal enum class WidgetLine(val sizeSp: Float, val weight: Int, val lineHeightSp: Float) {
    Speaker(13f, 400, 16f),
    Title(16f, 700, 20f),
    Subtitle(13f, 400, 16f),
}

internal class WidgetTextMetrics(private val context: Context, val size: WordSize = WordSize.Regular) {
    private val metrics get() = context.resources.displayMetrics
    private val scale get() = size.scale

    fun sized(size: WordSize) = if (size == this.size) this else WidgetTextMetrics(context, size)

    fun dp(sp: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics) / metrics.density

    val type: WidgetLineHeights
        get() = WidgetLineHeights(
            dp(WidgetLine.Speaker.lineHeightSp),
            dp(WidgetLine.Title.lineHeightSp),
            dp(WidgetLine.Subtitle.lineHeightSp),
        ).scaled(scale)

    val speakerGlyph: Float get() = dp(WidgetLine.Speaker.sizeSp * scale)

    private fun paint(line: WidgetLine) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, line.weight, false)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, line.sizeSp * scale, metrics)
    }

    fun height(line: WidgetLine): Float = paint(line).fontMetricsInt.let { it.descent - it.ascent } / metrics.density

    fun capTop(line: WidgetLine): Float {
        val paint = paint(line)
        val bounds = Rect().also { paint.getTextBounds("H", 0, 1, it) }
        return (-paint.fontMetricsInt.ascent + bounds.top) / metrics.density
    }

    fun width(text: String, line: WidgetLine): Float = paint(line).measureText(text) / metrics.density

    fun sideBearing(text: String, line: WidgetLine): Float {
        if (text.isEmpty() || Character.getDirectionality(text.codePointAt(0)).isRightToLeft()) return 0f
        val end = text.offsetByCodePoints(0, 1)
        val bounds = Rect().also { paint(line).getTextBounds(text, 0, end, it) }
        return bounds.left / metrics.density
    }

    fun endBearing(text: String, line: WidgetLine): Float {
        if (text.isEmpty()) return 0f
        val start = text.offsetByCodePoints(text.length, -1)
        val paint = paint(line)
        val bounds = Rect().also { paint.getTextBounds(text, start, text.length, it) }
        return (paint.measureText(text, start, text.length) - bounds.right) / metrics.density
    }

    fun wordsTop(words: WidgetWords): Float {
        if (!words.speaker) return capTop(WidgetLine.Title)
        val glyph = speakerGlyph
        val name = height(WidgetLine.Speaker)
        val row = maxOf(glyph, name)
        val ink = glyphBoundsOf(weighted(R.drawable.ic_speaker, glyph.dp))
        val glyphTop = (row - glyph) / 2 + glyph * ink.top / GRID
        return minOf(glyphTop, (row - name) / 2 + capTop(WidgetLine.Speaker))
    }

    fun descent(line: WidgetLine): Float = paint(line).fontMetricsInt.descent / metrics.density

    fun lines(text: String, line: WidgetLine, width: Float, max: Int): Int {
        if (max <= 1 || width <= 0f) return 1
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, TextPaint(paint(line)), (width * metrics.density).toInt())
            .setIncludePad(false)
            .setMaxLines(max)
            .build()
        return layout.lineCount.coerceIn(1, max)
    }

    fun offCentre(@DrawableRes glyph: Int, side: Float): Offset {
        val ink = glyphBoundsOf(weighted(glyph, side.dp))
        return Offset((ink.left + ink.right) / 2 - GRID / 2, (ink.top + ink.bottom) / 2 - GRID / 2) * (side / GRID)
    }

    fun sides(@DrawableRes glyph: Int): Pair<Float, Float> {
        val side = speakerGlyph
        val ink = glyphBoundsOf(weighted(glyph, side.dp))
        return side * ink.left / GRID to side * (GRID - ink.right) / GRID
    }

    private fun Byte.isRightToLeft() =
        this == Character.DIRECTIONALITY_RIGHT_TO_LEFT || this == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC

    private companion object {
        const val GRID = 256f
    }
}
