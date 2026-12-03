package io.github.hazymorning.amsel.ui.theme

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.scale
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.hazymorning.amsel.ui.model.ArtRef
import kotlin.math.abs
import kotlin.math.atan2
import kotlinx.coroutines.withContext

/** The only colour the interface takes from artwork, and only ever as a muted tint. */
@Immutable
data class CoverColors(val hue: Float, val saturation: Float) {
    /** Darker than [surface] by day and lighter at night, so the hue shows either way. */
    fun tint(surface: Color, night: Boolean): Color = tint(surface, night, 1f)

    /** Stronger than [tint], for a smaller area such as a page's head; the tint lies under all of Now Playing. */
    fun wash(surface: Color, night: Boolean): Color = tint(surface, night, WASH_STRENGTH)

    private fun tint(surface: Color, night: Boolean, by: Float): Color {
        val lightness = with(surface) { (maxOf(red, green, blue) + minOf(red, green, blue)) / 2 } +
            by * if (night) NIGHT_TINT_LIFT else -DAY_TINT_DEPTH
        val saturation = (TINT_SATURATION * strength * by).coerceAtMost(1f)
        return lerp(surface, hsl(hue, saturation, lightness.coerceIn(0f, 1f)), TINT_SHARE)
    }

    private val strength: Float get() = (saturation / FULL_SATURATION).coerceIn(0.4f, 1f)
}

private const val GREY = 0.12f
private const val MIN_CHROMA = 0.035f
private const val FULL_SATURATION = 0.45f

private const val TINT_SATURATION = 0.55f
private const val TINT_SHARE = 0.7f
private const val DAY_TINT_DEPTH = 0.035f
private const val NIGHT_TINT_LIFT = 0.04f

private const val WASH_STRENGTH = 1.6f

/** Plenty for a palette, and cheap to decode. */
private const val SAMPLE_PX = 64

/** Shared, so the screens showing one cover extract its hue once. */
private val cache = LruCache<String, Hue>(64)

private sealed interface Hue {
    data class Colored(val colors: CoverColors) : Hue

    data object Grey : Hue
}

/**
 * Null without a cover, when it cannot be read, or when it is black and white. The previous cover's hue
 * stays while the next one loads, so the tint does not flash.
 */
@Composable
fun rememberCoverColors(art: ArtRef?): CoverColors? {
    val context = LocalContext.current
    val key = art?.base
    val colors by produceState(initialValue = key?.let { (cache.get(it) as? Hue.Colored)?.colors }, key) {
        if (art == null || key == null) {
            value = null
            return@produceState
        }
        cache.get(key)?.let {
            value = (it as? Hue.Colored)?.colors
            return@produceState
        }
        val loader = SingletonImageLoader.get(context)
        val request = ImageRequest.Builder(context)
            .data(art.sized(SAMPLE_PX))
            .size(SAMPLE_PX)
            .allowHardware(false)
            .build()
        val result = loader.execute(request) as? SuccessResult
        if (result == null) {
            // A failure is not cached, so the cover is tried again the next time it shows.
            value = null
            return@produceState
        }
        // Coil's decoder context: off the main thread in the app, immediate in tests.
        val hue = withContext(loader.defaults.decoderCoroutineContext) { hueOf(result.image.toBitmap()) }
        cache.put(key, hue)
        value = (hue as? Hue.Colored)?.colors
    }
    return colors
}

/** As [rememberCoverColors], for a cover already loaded; off the main thread. */
fun coverColorsOf(cover: Bitmap): CoverColors? {
    val sample = if (cover.width > SAMPLE_PX || cover.height > SAMPLE_PX) cover.scale(SAMPLE_PX, SAMPLE_PX) else cover
    return (hueOf(sample) as? Hue.Colored)?.colors
}

private fun hueOf(cover: Bitmap): Hue = hueOf(
    Palette.from(cover)
        .maximumColorCount(16)
        // Palette's default filter also drops hues 10–37° (a guard for skin), leaving brown and
        // orange covers colourless; skip only near-black and near-white.
        .clearFilters()
        .addFilter { _, hsl -> hsl[2] in 0.05f..0.95f }
        .generate(),
)

private fun hueOf(palette: Palette): Hue {
    val swatches = palette.swatches
    val total = swatches.sumOf { it.population }.toFloat().coerceAtLeast(1f)
    val weight = FloatArray(HUE_BINS)
    val x = FloatArray(HUE_BINS)
    val y = FloatArray(HUE_BINS)
    val saturation = FloatArray(HUE_BINS)
    var colour = 0f
    for (swatch in swatches) {
        val (h, s, l) = swatch.hsl
        val chroma = s * (1f - abs(2f * l - 1f))
        if (s < GREY || chroma < MIN_CHROMA) continue
        val w = swatch.population * chroma
        val bin = (h / (360f / HUE_BINS)).toInt().coerceIn(0, HUE_BINS - 1)
        val angle = Math.toRadians(h.toDouble())
        weight[bin] += w
        x[bin] += w * kotlin.math.cos(angle).toFloat()
        y[bin] += w * kotlin.math.sin(angle).toFloat()
        saturation[bin] += w * s
        colour += w
    }
    if (colour / total < MIN_COLOUR) return Hue.Grey
    fun family(b: Int) = (-1..1).map { (b + it + HUE_BINS) % HUE_BINS }
    val best = (0 until HUE_BINS).maxBy { b -> family(b).sumOf { weight[it].toDouble() } }
    val bins = family(best)
    val w = bins.sumOf { weight[it].toDouble() }.toFloat()
    val hue = Math.toDegrees(atan2(bins.sumOf { y[it].toDouble() }, bins.sumOf { x[it].toDouble() })).toFloat()
    return Hue.Colored(CoverColors((hue + 360f) % 360f, bins.sumOf { saturation[it].toDouble() }.toFloat() / w))
}

/** 30° bins, judged three at a time so a hue family split by a bin edge still counts whole. */
private const val HUE_BINS = 12

private const val MIN_COLOUR = 0.03f

internal fun hsl(hue: Float, saturation: Float, lightness: Float) =
    Color.hsl(hue, saturation.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f))
