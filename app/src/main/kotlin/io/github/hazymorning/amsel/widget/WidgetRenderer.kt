package io.github.hazymorning.amsel.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.LruCache
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.os.BundleCompat
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class WidgetRenderer(private val context: Context, private val images: ImageLoader) {
    val views = WidgetViews(context)
    private val manager = AppWidgetManager.getInstance(context)
    private val density get() = context.resources.displayMetrics.density

    private val shaped = object : LruCache<String, Bitmap>(SHAPED_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val blanks = HashMap<Int, Bitmap>()

    /** By cover. A cover that does not load is tried again at the next draw. */
    private val schemes = LruCache<String, CoverScheme>(COVERS)

    /** A Glow widget's, by cover. */
    private val glows = LruCache<String, WidgetGlow>(COVERS)

    /** A Dots widget's covers, by cover and side. */
    private val dots = object : LruCache<String, DottedCover>(SHAPED_BYTES / 2) {
        override fun sizeOf(key: String, value: DottedCover) = value.day.byteCount + value.night.byteCount
    }

    /** In dp. Before Android 12: portrait (min width, max height), then landscape, as [WidgetViews.build] needs. */
    fun sizes(id: Int, kind: WidgetKind): List<SizeF> {
        val options = manager.getAppWidgetOptions(id) ?: return listOf(kind.start)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listed = BundleCompat.getParcelableArrayList(
                options,
                AppWidgetManager.OPTION_APPWIDGET_SIZES,
                SizeF::class.java,
            )
            if (!listed.isNullOrEmpty()) return listed
        }
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).toFloat()
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).toFloat()
        if (minWidth <= 0f || maxHeight <= 0f) return listOf(kind.start)
        return listOf(SizeF(minWidth, maxHeight), SizeF(maxWidth, minHeight))
    }

    /**
     * [taps] false draws without click intents; with [nowPlaying] a tap on the widget opens Now Playing, else Amsel.
     * [clearInk] null asks the wallpaper.
     */
    suspend fun draw(
        id: Int,
        kind: WidgetKind,
        setup: WidgetSetup,
        look: WidgetContent,
        sizes: List<SizeF>,
        taps: Boolean = true,
        nowPlaying: Boolean = false,
        clearInk: Boolean? = null,
        theme: WidgetTheme = WidgetTheme(),
    ): RemoteViews {
        val fits = sizes.map { views.fit(it.width, it.height, kind, setup, look) }
        val pictures = pictures(setup, look, fits, faces(setup, fits), theme.css)
        val ink = setup.style == WidgetStyle.Clear && (clearInk ?: wallpaperWantsDarkText(context))
        return views.build(id, setup, look, fits, pictures, ink, taps, nowPlaying, theme)
    }

    private suspend fun pictures(
        setup: WidgetSetup,
        look: WidgetContent,
        fits: List<WidgetFit>,
        faces: Map<String, Bitmap>,
        css: WidgetCss,
    ): WidgetBitmaps {
        val playing = !look.resting
        val style = setup.style
        val covered = fits.filter { it.form in Covered && it.art > 0f }.map { views.px(it.art) }
        val tiles = fits.filter { it.form == WidgetForm.Tile }
        val bare = tiles.filter { it.buttons == 0 }.map { views.px(minOf(it.width, it.height)) }
        val large = look.artLarge ?: look.art
        val sides = (covered + bare).distinct()
        val art = if (!playing || style == WidgetStyle.Dots) emptyMap() else pictured(large, sides)
        val dotted = if (playing && style == WidgetStyle.Dots) dotted(large, sides, css) else emptyMap()
        val item = setup.shown(look, 1).firstOrNull()?.value
            ?.takeIf { it.button == WidgetButton.PlayItem }?.item?.art
        val buttoned = tiles.filter { it.buttons > 0 }.map { views.px(minOf(it.width, it.height)) }
        val tileArt = pictured(item, buttoned.distinct())
        // Blank shapes: the empty cover, and the night tint's mask over every cover shown.
        val shapes = covered + art.keys + tileArt.keys
        val scheme = if (playing && style.coverColours) scheme(look.art) else null
        // As large as the largest size shows it; one picture serves every size.
        val side = fits.maxOf { views.px(maxOf(it.width, it.height)) }.coerceIn(MIN_SOURCE_PX, BACKDROP_PX)
        return WidgetBitmaps(
            scheme = scheme,
            backdrop = large?.takeIf { scheme != null && style == WidgetStyle.Fade }?.let { load(it, side) },
            glow = large?.takeIf { playing && style == WidgetStyle.Glow }?.let { glow(it) },
            art = art,
            dots = dotted,
            faces = faces,
            tiles = tileArt,
            blanks = shapes.distinct().associateWith(::blank),
        )
    }

    private suspend fun faces(setup: WidgetSetup, fits: List<WidgetFit>): Map<String, Bitmap> {
        val bare = setup.cells == WidgetCells.None
        val cells = fits.mapNotNull { cellSize(it, bare) }.map { (w, h) -> views.px(w) to views.px(h) }.distinct()
        val arts = setup.slots.filter { it.button == WidgetButton.PlayItem }.mapNotNull { it.item?.art }.distinct()
        return buildMap {
            for (art in arts) {
                for ((width, height) in cells) shaped(art, width, height)?.let { put(faceKey(art, width, height), it) }
            }
        }
    }

    private suspend fun pictured(url: String?, sides: List<Int>): Map<Int, Bitmap> {
        if (url == null) return emptyMap()
        return sides.mapNotNull { side -> shaped(url, side)?.let { side to it } }.toMap()
    }

    private suspend fun shaped(url: String, width: Int, height: Int = width): Bitmap? {
        val key = faceKey(url, width, height)
        shaped.get(key)?.let { return it }
        val source = load(url, maxOf(width, height, MIN_SOURCE_PX)) ?: return null
        val made = withContext(Dispatchers.Default) { WidgetArt.shaped(source, width, density, height) }
        shaped.put(key, made)
        return made
    }

    private suspend fun glow(url: String): WidgetGlow? {
        glows.get(url)?.let { return it }
        val cover = load(url, MIN_SOURCE_PX) ?: return null
        val made = withContext(Dispatchers.Default) { WidgetGlow.of(cover) }
        glows.put(url, made)
        return made
    }

    /** In the words' colour of Amsel's own, by day and at night, as the style sheet may set them. */
    private suspend fun dotted(url: String?, sides: List<Int>, css: WidgetCss): Map<Int, DottedCover> {
        if (url == null) return emptyMap()
        val day = OwnColors(css, night = false)
        val night = OwnColors(css, night = true)
        return sides.mapNotNull { side ->
            val key = "dots:${day.words}:${day.darkInk}:${night.words}:${night.darkInk}:" + faceKey(url, side, side)
            val made = dots.get(key) ?: load(url, maxOf(side, MIN_SOURCE_PX))?.let { source ->
                withContext(Dispatchers.Default) {
                    DottedCover(
                        WidgetArt.dotted(source, side, density, day.words, dark = day.darkInk),
                        WidgetArt.dotted(source, side, density, night.words, dark = night.darkInk),
                    )
                }
            }?.also { dots.put(key, it) }
            made?.let { side to it }
        }.toMap()
    }

    private suspend fun scheme(url: String?): CoverScheme? {
        if (url == null) return null
        schemes.get(url)?.let { return it }
        val bitmap = load(url, SCHEME_PX) ?: return null
        val scheme = withContext(Dispatchers.Default) { CoverScheme.of(bitmap) }
        schemes.put(url, scheme)
        return scheme
    }

    private fun blank(side: Int): Bitmap = synchronized(blanks) {
        blanks.getOrPut(side) { WidgetArt.blank(side, density) }
    }

    private suspend fun load(url: String, px: Int): Bitmap? {
        val request = ImageRequest.Builder(context).data(url).size(px).allowHardware(false).build()
        return (images.execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    /** On sign-out: no cover of the previous user's music stays in memory; blanks hold none. */
    fun forget() {
        shaped.evictAll()
        schemes.evictAll()
        glows.evictAll()
        dots.evictAll()
    }

    private companion object {
        /** About four sharp covers at two sizes each. */
        const val SHAPED_BYTES = 8 * 1024 * 1024

        /** The current and the previous cover of each speaker a widget shows, about. */
        const val COVERS = 8

        /** As Android samples a cover for its media controls' colours. */
        const val SCHEME_PX = 112

        /** A small cover is scaled down from at least this, which keeps the picture sharp. */
        const val MIN_SOURCE_PX = 128

        /** Sharp across a large widget, and well within what a launcher takes for a widget's pictures. */
        const val BACKDROP_PX = 1024
    }
}

/** The forms with a sharp cover beside or above the text. */
private val Covered = setOf(WidgetForm.Bar, WidgetForm.Player, WidgetForm.Poster)
