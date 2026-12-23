package io.github.hazymorning.amsel.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.hazymorning.amsel.ui.model.ArtRef
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import kotlin.math.abs
import kotlin.math.atan2
import kotlinx.coroutines.withContext

/**
 * The only colour the interface takes from artwork, never so strong that the page's secondary words fall under 4.5:1 on
 * it.
 */
@Immutable
data class CoverColors(val hue: Float, val saturation: Float) {
    fun tint(scheme: ColorScheme): Color = readable(scheme, 1f)

    fun wash(scheme: ColorScheme): Color = readable(scheme, WASH_STRENGTH)

    private fun readable(scheme: ColorScheme, strongest: Float): Color {
        fun at(by: Float) = blend(scheme.surface, scheme.isNight, by)
        fun reads(by: Float) = contrast(scheme.onSurfaceVariant, at(by)) >= SECONDARY_CONTRAST
        if (reads(strongest)) return at(strongest)
        return at(largest(strongest.toDouble(), READABLE_STEPS) { reads(it.toFloat()) }.toFloat())
    }

    private fun blend(surface: Color, night: Boolean, by: Float): Color {
        val lightness = with(surface) { (maxOf(red, green, blue) + minOf(red, green, blue)) / 2 } +
            by * if (night) NIGHT_TINT_LIFT else -DAY_TINT_DEPTH
        val saturation = (TINT_SATURATION * strength * by).coerceAtMost(1f)
        return lerp(surface, hsl(hue, saturation, lightness.coerceIn(0f, 1f)), TINT_SHARE)
    }

    private val strength: Float get() = (saturation / FULL_SATURATION).coerceIn(0.4f, 1f)
}

internal inline fun largest(limit: Double, steps: Int, fits: (Double) -> Boolean): Double {
    var low = 0.0
    var high = limit
    repeat(steps) {
        val middle = (low + high) / 2
        if (fits(middle)) low = middle else high = middle
    }
    return low
}

internal fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

private const val GREY = 0.12f
private const val MIN_CHROMA = 0.035f
private const val FULL_SATURATION = 0.45f

private const val TINT_SATURATION = 0.55f
private const val TINT_SHARE = 0.7f
private const val DAY_TINT_DEPTH = 0.035f
private const val NIGHT_TINT_LIFT = 0.04f

private const val WASH_STRENGTH = 1.6f

private const val SECONDARY_CONTRAST = 4.5f

private const val READABLE_STEPS = 11

private const val SAMPLE_PX = 64

/** Empty for a cover without a colour of its own. */
private val cache = LruCache<String, Optional<CoverColors>>(64)

@Composable
fun rememberCoverColors(art: ArtRef?): CoverColors? {
    val context = LocalContext.current
    val key = art?.base
    val colors by produceState(initialValue = key?.let(cache::get)?.getOrNull(), key) {
        value = art?.let { cache.get(it.base) ?: load(context, it) }?.getOrNull()
    }
    return colors
}

private suspend fun load(context: Context, art: ArtRef): Optional<CoverColors>? {
    val loader = SingletonImageLoader.get(context)
    val sample = art.sized(SAMPLE_PX)
    val request = ImageRequest.Builder(context).data(sample).size(SAMPLE_PX).allowHardware(false).build()
    val result = loader.execute(request) as? SuccessResult ?: return null
    val colors = withContext(loader.defaults.decoderCoroutineContext) { colorsOf(result.image.toBitmap()) }
    return Optional.ofNullable(colors).also { cache.put(art.base, it) }
}

private fun colorsOf(cover: Bitmap): CoverColors? {
    val swatches = Palette.from(cover)
        .maximumColorCount(16)
        .clearFilters()
        .addFilter { _, hsl -> hsl[2] in 0.05f..0.95f }
        .generate()
        .swatches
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
    if (colour / total < MIN_COLOUR) return null
    fun family(b: Int) = (-1..1).map { (b + it + HUE_BINS) % HUE_BINS }
    val best = (0 until HUE_BINS).maxBy { b -> family(b).sumOf { weight[it].toDouble() } }
    val bins = family(best)
    val w = bins.sumOf { weight[it].toDouble() }.toFloat()
    val hue = Math.toDegrees(atan2(bins.sumOf { y[it].toDouble() }, bins.sumOf { x[it].toDouble() })).toFloat()
    return CoverColors((hue + 360f) % 360f, bins.sumOf { saturation[it].toDouble() }.toFloat() / w)
}

private const val HUE_BINS = 12

private const val MIN_COLOUR = 0.03f

internal fun hsl(hue: Float, saturation: Float, lightness: Float) =
    Color.hsl(hue, saturation.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f))
