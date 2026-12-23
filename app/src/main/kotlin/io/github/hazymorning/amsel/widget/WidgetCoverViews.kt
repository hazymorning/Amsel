package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.weighted
import io.github.hazymorning.amsel.widget.WidgetSizes.PADDING

internal fun WidgetDrawing.art(views: RemoteViews, fit: WidgetFit) = with(views) {
    shows(R.id.widget_art_box, fit.art > 0f)
    if (fit.art <= 0f) return@with
    val side = px(fit.art)
    val shown = showsCover(this, R.id.widget_art, R.id.widget_art_night, side, pictures.art[side], pictures.dots[side])
    val widest =
        if (fit.form == WidgetForm.Player) px((fit.width - 2 * PADDING) * WidgetSizes.ART_SHARE) else Int.MAX_VALUE
    for (view in listOf(R.id.widget_art, R.id.widget_art_night, R.id.widget_art_blank)) {
        setInt(view, "setMaxWidth", widest)
    }
    val large = fit.art >= LARGE_GLYPH_FROM
    shows(R.id.widget_art_blank, !shown)
    shows(R.id.widget_art_glyph, !shown && !large)
    shows(R.id.widget_art_glyph_large, !shown && large)
    if (shown) return@with
    pictures.blanks[side]?.let { setImageViewBitmap(R.id.widget_art_blank, it) }
    glyphColor(context, R.id.widget_art_blank, colors.cellColor, ink?.cell)
    val glyph = if (large) R.id.widget_art_glyph_large else R.id.widget_art_glyph
    val size = if (large) LARGE_GLYPH else WidgetSizes.GLYPH
    val (x, y) = text.offCentre(R.drawable.ic_track, size)
    setImageViewResource(glyph, weighted(R.drawable.ic_track, size.dp))
    glyphColor(context, glyph, colors.quiet, ink?.quiet)
    setViewPadding(glyph, px(GLYPH_ROOM - x), px(GLYPH_ROOM - y), px(GLYPH_ROOM + x), px(GLYPH_ROOM + y))
}

internal fun WidgetDrawing.showsCover(
    views: RemoteViews,
    view: Int,
    nightView: Int,
    side: Int,
    picture: Bitmap?,
    dots: DayNightBitmap?,
): Boolean = with(views) {
    val shade = if (picture != null) pictures.blanks[side] else null
    picture?.let { setImageViewBitmap(view, it) }
    shade?.let { setImageViewBitmap(nightView, it) }
    dots?.let { image(view, pick(it)) }
    shows(view, picture != null || dots != null)
    shows(nightView, shade != null)
    picture != null || dots != null
}

internal fun WidgetDrawing.backdrop(views: RemoteViews, fade: WidgetFade, hidden: Boolean = false) = with(views) {
    val cover = pictures.backdrop.takeUnless { hidden }
    val glow = pictures.glow.takeUnless { hidden }
    val tints = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    shows(R.id.widget_backdrop_cover, cover != null || glow != null)
    shows(R.id.widget_backdrop_cover_night, cover != null && tints)
    shows(R.id.widget_backdrop_scrim, cover != null)
    imageTint(R.id.widget_backdrop_cover, lift.takeIf { cover != null })
    glow?.let { image(R.id.widget_backdrop_cover, pick(it)) }
    if (cover == null) return@with
    setImageViewBitmap(R.id.widget_backdrop_cover, if (tints) cover else tonedBackdrop)
    if (tints) setImageViewBitmap(R.id.widget_backdrop_cover_night, cover)
    imageTint(R.id.widget_backdrop_cover_night, dim)
    setImageViewBitmap(R.id.widget_backdrop_scrim, fade.mask())
    glyphColor(context, R.id.widget_backdrop_scrim, colors.cellColor, ink?.ground)
}

internal fun WidgetDrawing.toned(cover: Bitmap): Bitmap =
    WidgetFade.toned(cover, lift?.day ?: Color.TRANSPARENT, dim.day)

private val WidgetDrawing.lift: DayNightColor?
    get() = ink?.let { pick(WidgetFade.lift(it.ground.day), Color.TRANSPARENT) }

private val WidgetDrawing.dim: DayNightColor get() = pick(Color.TRANSPARENT, WidgetFade.dim)

private const val LARGE_GLYPH_FROM = 128f
private const val LARGE_GLYPH = 32f

private const val GLYPH_ROOM = 4f
