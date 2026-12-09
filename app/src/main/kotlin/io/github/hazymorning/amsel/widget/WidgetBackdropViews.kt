package io.github.hazymorning.amsel.widget

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews
import io.github.hazymorning.amsel.R

/**
 * The widget_backdrop.xml layers: Fade's cover, toned, under its colour; or Glow's field. From Android 12 Fade's
 * cover lies twice, lifted by day and dimmed at night as tints blend it; before, it is toned as drawn.
 */
internal class WidgetBackdropViews(
    private val context: Context,
    private val pictures: WidgetBitmaps,
    private val tone: WidgetColors,
    private val ink: WidgetInk?,
    private val pick: DayOrNight,
    private val playing: Boolean,
    private val fades: Boolean,
) {
    private val tints = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    private val lift = ink?.let { pick(WidgetFade.lift(it.ground.day), Color.TRANSPARENT) }
    private val dim = pick(Color.TRANSPARENT, WidgetFade.dim)

    /** Toned once for every size the widget is drawn at. */
    private val toned by lazy {
        val cover = pictures.backdrop
        if (cover == null || lift == null) null else WidgetFade.toned(cover, lift.day, dim.day)
    }

    /** [fade]: the colour's corner; null shows Fade's cover without its colour. */
    fun fill(views: RemoteViews, fade: WidgetFade?, hidden: Boolean) = with(views) {
        val cover = pictures.backdrop?.takeIf { playing && fades && !hidden && lift != null }
        val glow = pictures.glow?.takeIf { playing && !hidden }
        shows(R.id.widget_backdrop_cover, cover != null || glow != null)
        shows(R.id.widget_backdrop_cover_night, cover != null && tints)
        shows(R.id.widget_backdrop_scrim, cover != null && fade != null)
        if (cover == null || lift == null) {
            imageTint(R.id.widget_backdrop_cover, null)
            glow?.let {
                pick.both(it.day, it.night).let { (day, night) -> image(R.id.widget_backdrop_cover, day, night) }
            }
            return@with
        }
        if (tints) {
            setImageViewBitmap(R.id.widget_backdrop_cover, cover)
            setImageViewBitmap(R.id.widget_backdrop_cover_night, cover)
            imageTint(R.id.widget_backdrop_cover, lift)
            imageTint(R.id.widget_backdrop_cover_night, dim)
        } else {
            toned?.let { setImageViewBitmap(R.id.widget_backdrop_cover, it) }
        }
        if (fade == null) return@with
        setImageViewBitmap(R.id.widget_backdrop_scrim, fade.mask())
        glyphColor(context, R.id.widget_backdrop_scrim, tone.cellColor, ink?.ground)
    }
}
