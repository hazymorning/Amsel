package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetScrimTest {
    private fun filled(color: Int) = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun over(cover: Int, scrim: WidgetScrim, alpha: Float) =
        ColorUtils.blendARGB(cover, scrim.colour, alpha) or Color.BLACK

    @Test fun aDarkCoverShowsThroughAndALightOneTakesMoreColour() {
        val dark = filled(Color.rgb(20, 30, 40)).let { WidgetScrim.of(it, CoverScheme.of(it)) }
        assertEquals(0.3f, dark.floor, 0.001f)
        assertEquals(0.75f, dark.side, 0.001f)
        val light = filled(Color.rgb(235, 230, 220)).let { WidgetScrim.of(it, CoverScheme.of(it)) }
        assertTrue(light.floor > dark.floor)
        assertTrue(light.side > dark.side)
    }

    /** Even where the cover is white, the quiet words keep 4.5:1 where the words are and the glyphs 3:1 across. */
    @Test fun theQuietColourReadsOverEveryCover() {
        val covers = listOf(Color.WHITE, Color.YELLOW, Color.CYAN, Color.rgb(235, 230, 220), Color.rgb(200, 30, 40))
        for (cover in covers) {
            val scheme = CoverScheme.of(filled(cover))
            val scrim = WidgetScrim.of(filled(cover), scheme)
            assertTrue(ColorUtils.calculateContrast(scheme.quiet, over(cover, scrim, scrim.side)) >= 4.5)
            assertTrue(ColorUtils.calculateContrast(scheme.quiet, over(cover, scrim, scrim.floor)) >= 3.0)
        }
    }

    @Test fun theColourIsThickestAtTheWordsAndThinsAcross() {
        val scrim = WidgetScrim(Color.BLUE, 0.4f, 0.88f)
        val left = scrim.fade(left = true)
        assertEquals(224, Color.alpha(left.getPixel(0, 0)))
        assertEquals(102, Color.alpha(left.getPixel(left.width - 1, 0)))
        val right = scrim.fade(left = false)
        assertEquals(224, Color.alpha(right.getPixel(right.width - 1, 0)))
        assertEquals(Color.BLUE, right.getPixel(right.width - 1, 0) or Color.BLACK)
    }
}
