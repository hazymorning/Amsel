package io.github.hazymorning.amsel.widget

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.util.lruCache
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class WidgetRenderer(
    private val context: Context,
    private val images: ImageLoader,
    private val wantsDarkText: () -> Boolean = { wallpaperWantsDarkText(context) },
) {
    val views = WidgetViews(context)
    private val density get() = context.resources.displayMetrics.density

    private val shapes = lruCache<String, Bitmap>(SHAPES_BYTES, sizeOf = { _, shape -> shape.byteCount })
    private val dots =
        lruCache<String, DayNightBitmap>(DOTS_BYTES, sizeOf = { _, dots -> dots.day.byteCount + dots.night.byteCount })
    private val schemes = LruCache<String, CoverScheme>(COVERS)
    private val glows = LruCache<String, DayNightBitmap>(COVERS)

    suspend fun draw(
        id: Int,
        kind: WidgetKind,
        setup: WidgetSetup,
        content: WidgetContent,
        sizes: List<SizeF>,
        theme: WidgetTheme,
        taps: Boolean = true,
        nowPlaying: Boolean = false,
    ): RemoteViews {
        val fits = sizes.map { views.fit(it.width, it.height, kind, setup, content) }
        val pictures = pictures(setup, content, fits, theme.css)
        val clearInk = setup.style == WidgetStyle.Clear && wantsDarkText()
        return views.build(id, setup, content, fits, pictures, clearInk, taps, nowPlaying, theme)
    }

    private suspend fun pictures(
        setup: WidgetSetup,
        content: WidgetContent,
        fits: List<WidgetFit>,
        css: WidgetCss,
    ): WidgetBitmaps {
        val style = setup.style
        val cover = if (content.resting) null else content.artLarge ?: content.art
        val scheme = content.art?.takeIf { !content.resting && style.coverColours }?.let { scheme(it) }
        val beside = fits.filter { it.art > 0f }.map { views.px(it.art) }
        val (buttons, covers) = fits.filter { it.form == WidgetForm.Tile }.partition { it.buttons > 0 }
        val sides = beside + covers.map(::side)
        val dotted = style == WidgetStyle.Dots
        val art = if (dotted) emptyMap() else bySide(cover, sides) { url, side -> shape(url, side, side) }
        val first = setup.shown(content, 1).firstOrNull()?.value
        val item = first?.item?.takeIf { first.button == WidgetButton.PlayItem }
        val tiles = bySide(item?.art, buttons.map(::side)) { url, side -> shape(url, side, side) }
        val longest = fits.maxOf { views.px(maxOf(it.width, it.height)) }.coerceIn(MIN_SOURCE_PX, BACKDROP_PX)
        return WidgetBitmaps(
            scheme = scheme,
            backdrop = cover?.takeIf { scheme != null && style == WidgetStyle.Fade }?.let { load(it, longest) },
            glow = cover?.takeIf { style == WidgetStyle.Glow }?.let { url ->
                glows.getOrMake(url, url, MIN_SOURCE_PX, WidgetGlow::of)
            },
            art = art,
            dots = if (dotted) dots(cover, sides, css) else emptyMap(),
            faces = faces(setup, fits),
            tiles = tiles,
            blanks = (beside + art.keys + tiles.keys).distinct().associateWith(::blank),
        )
    }

    private fun side(tile: WidgetFit) = views.px(minOf(tile.width, tile.height))

    private suspend fun faces(setup: WidgetSetup, fits: List<WidgetFit>): Map<String, Bitmap> {
        val bare = setup.cells == WidgetCells.None
        val cells = fits.mapNotNull { cellSize(it, bare) }.map { (w, h) -> views.px(w) to views.px(h) }.distinct()
        val arts = setup.slots.filter { it.button == WidgetButton.PlayItem }.mapNotNull { it.item?.art }.distinct()
        return buildMap {
            for (art in arts) {
                for ((width, height) in cells) shape(art, width, height)?.let { put(faceKey(art, width, height), it) }
            }
        }
    }

    private suspend fun dots(cover: String?, sides: List<Int>, css: WidgetCss): Map<Int, DayNightBitmap> {
        val day = OwnColors(css, night = false)
        val night = OwnColors(css, night = true)
        val inks = "${day.words}:${day.darkInk}:${night.words}:${night.darkInk}"
        return bySide(cover, sides) { url, side ->
            dots.getOrMake("$inks:" + faceKey(url, side, side), url, maxOf(side, MIN_SOURCE_PX)) { source ->
                DayNightBitmap(
                    WidgetArt.dotted(source, side, density, day.words, dark = day.darkInk),
                    WidgetArt.dotted(source, side, density, night.words, dark = night.darkInk),
                )
            }
        }
    }

    private suspend fun scheme(url: String): CoverScheme? = schemes.getOrMake(url, url, SCHEME_PX, CoverScheme::of)

    private suspend fun shape(url: String, width: Int, height: Int): Bitmap? =
        shapes.getOrMake(faceKey(url, width, height), url, maxOf(width, height, MIN_SOURCE_PX)) { source ->
            WidgetArt.shaped(source, width, height, density)
        }

    private fun blank(side: Int): Bitmap =
        shapes["$side"] ?: WidgetArt.blank(side, density).also { shapes.put("$side", it) }

    private inline fun <T> bySide(url: String?, sides: List<Int>, make: (String, Int) -> T?): Map<Int, T> = buildMap {
        if (url != null) for (side in sides.distinct()) make(url, side)?.let { put(side, it) }
    }

    private suspend fun <T : Any> LruCache<String, T>.getOrMake(
        key: String,
        url: String,
        px: Int,
        make: (Bitmap) -> T,
    ): T? {
        get(key)?.let { return it }
        val source = load(url, px) ?: return null
        return withContext(Dispatchers.Default) { make(source) }.also { put(key, it) }
    }

    private suspend fun load(url: String, px: Int): Bitmap? {
        val request = ImageRequest.Builder(context).data(url).size(px).allowHardware(false).build()
        return (images.execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    /** On sign-out: no cover of the previous user's music stays in memory. */
    fun forget() {
        for (cache in listOf(shapes, dots, schemes, glows)) cache.evictAll()
    }

    private companion object {
        const val SHAPES_BYTES = 8 * 1024 * 1024
        const val DOTS_BYTES = 4 * 1024 * 1024

        const val COVERS = 8

        const val SCHEME_PX = 112

        const val MIN_SOURCE_PX = 128

        const val BACKDROP_PX = 1024
    }
}
