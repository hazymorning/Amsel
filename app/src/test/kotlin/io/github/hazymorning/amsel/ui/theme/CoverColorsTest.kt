package io.github.hazymorning.amsel.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import io.github.hazymorning.amsel.testing.SampleCovers
import io.github.hazymorning.amsel.ui.model.ArtRef
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverColorsTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun loader() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(context).components {
                add(SampleCovers())
            }.coroutineContext(Dispatchers.Unconfined).build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun reset() = SingletonImageLoader.reset()

    @Test fun takesTheCoversHue() {
        var colors: CoverColors? = null
        compose.setContent { colors = rememberCoverColors(ArtRef("sample:album/1")) }
        compose.waitForIdle()
        assertNotNull("No hue from the sample cover", colors)
    }

    @Test fun noCoverLendsNothing() {
        var colors: CoverColors? = CoverColors(0f, 1f)
        compose.setContent { colors = rememberCoverColors(null) }
        compose.waitForIdle()
        assertEquals(null, colors)
    }

    @Test fun aTintedPageStillReadsAsThePageAndCarriesItsText() {
        for ((night, s) in listOf(false to LightColors, true to DarkColors)) {
            for (seed in seeds) {
                val tinted = coverColorsOf(seed).tint(s)
                assertTrue("tint of $seed night=$night strays", contrast(tinted, s.surface) < 1.3f)
                assertTrue("ink on tint of $seed night=$night", contrast(s.onSurface, tinted) >= 7f)
                assertTrue("secondary on tint of $seed night=$night", contrast(s.onSurfaceVariant, tinted) >= 4.5f)
            }
        }
    }

    // Cards and page heads carry secondary words on the wash: every hue, as grey or as vivid as a cover gets.
    @Test fun everyHueKeepsTheSecondaryWordsReadable() = everyHue { what, s, colors ->
        for ((name, paper) in listOf("tint" to colors.tint(s), "wash" to colors.wash(s))) {
            val secondary = contrast(s.onSurfaceVariant, paper)
            assertTrue("secondary on the $name of $what is %.2f:1".format(secondary), secondary >= 4.5f)
            assertTrue("ink on the $name of $what", contrast(s.onSurface, paper) >= 7f)
        }
    }

    // Where the words need it the wash gives way, but never so far that it shows less of the hue than the tint.
    @Test fun aWashGivesWayOnlyAsFarAsTheWordsNeed() = everyHue { what, s, colors ->
        val wash = distance(colors.wash(s), s.surface)
        val tint = distance(colors.tint(s), s.surface)
        assertTrue("the wash of $what is %.4f off the page, the tint %.4f".format(wash, tint), wash >= tint)
    }

    private fun everyHue(check: (String, ColorScheme, CoverColors) -> Unit) {
        for ((night, s) in listOf(false to LightColors, true to DarkColors)) {
            for (hue in 0 until 360 step 5) {
                for (saturation in listOf(0.12f, 0.3f, 0.45f, 1f)) {
                    check("hue $hue at $saturation, night=$night", s, CoverColors(hue.toFloat(), saturation))
                }
            }
        }
    }
}

private val seeds = listOf(
    Color(0xFFFFEB3B),
    Color(0xFF0D47A1),
    Color(0xFFE53935),
    Color(0xFF00E676),
    Color(0xFF7A4E2D),
    Color(0xFF6D597A),
    Color(0xFF00BCD4),
    Color(0xFF2F4858),
)

private fun coverColorsOf(seed: Color): CoverColors = seed.hsl().let { (hue, saturation) ->
    CoverColors(hue, saturation)
}

private fun Color.hsl(): FloatArray = FloatArray(3).also { ColorUtils.colorToHSL(toArgb(), it) }

/** How far apart two colours look: their distance in Oklab. */
private fun distance(a: Color, b: Color): Float {
    val x = a.convert(ColorSpaces.Oklab)
    val y = b.convert(ColorSpaces.Oklab)
    return hypot(hypot(x.red - y.red, x.green - y.green), x.blue - y.blue)
}
