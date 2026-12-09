package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverSchemeTest {
    private fun filled(color: Int) = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun lab(argb: Int) = DoubleArray(3).also { ColorUtils.colorToLAB(argb, it) }

    private fun tone(argb: Int) = lab(argb)[0]

    private fun chroma(argb: Int) = lab(argb).let { hypot(it[1], it[2]) }

    @Test fun everyColourStandsAtItsTone() {
        val covers = listOf(Color.WHITE, Color.BLACK, Color.YELLOW, Color.BLUE, Color.rgb(200, 30, 40))
        for (scheme in covers.map { CoverScheme.of(filled(it)) } + CoverScheme.of(WidgetSample.cover("album_1"))) {
            for (tone in listOf(10.0, 30.0, 40.0, 56.0, 72.0, 80.0, 90.0, 95.0, 99.0)) {
                for (colour in listOf(scheme.accent(tone), scheme.neutral(tone), scheme.neutralVariant(tone))) {
                    assertEquals(tone, tone(colour), 0.6)
                }
                assertEquals(tone, tone(scheme.vivid(tone)), 0.6)
            }
        }
    }

    @Test fun aGreyCoverGivesGreys() {
        val scheme = CoverScheme.of(filled(Color.rgb(120, 120, 120)))
        for (colour in listOf(scheme.accent(90.0), scheme.accent(30.0), scheme.neutral(95.0), scheme.vivid(56.0))) {
            assertEquals(Color.red(colour), Color.green(colour))
            assertEquals(Color.green(colour), Color.blue(colour))
        }
    }

    /** Within a step the eye barely sees (ΔE under 5) of the play cell and the deep colour Android gives them. */
    @Test fun aCoverGivesTheColoursAndroidWould() {
        val material = mapOf(
            "podcast_2" to listOf(0xFFFFDBCF, 0xFF812900),
            "podcast_3" to listOf(0xFFD8E2FF, 0xFF2B4679),
            "playlist_2" to listOf(0xFFC8E9EB, 0xFF2E4C4E),
            "artist_3" to listOf(0xFFF4DFC8, 0xFF524533),
        )
        for ((name, colours) in material) {
            val scheme = CoverScheme.of(WidgetSample.cover(name))
            for ((ours, theirs) in listOf(scheme.accent(90.0), scheme.accent(30.0)).zip(colours)) {
                val apart = ColorUtils.distanceEuclidean(lab(ours), lab(theirs.toInt()))
                assertTrue("$name: ${Integer.toHexString(ours)}", apart < 5.0)
            }
        }
    }

    @Test fun theVividColourIsTheCoversHueAtItsStrongest() {
        for (name in listOf("podcast_2", "podcast_3", "playlist_2", "album_1")) {
            val scheme = CoverScheme.of(WidgetSample.cover(name))
            assertTrue(name, chroma(scheme.vivid(56.0)) > chroma(scheme.accent(56.0)))
        }
    }
}
