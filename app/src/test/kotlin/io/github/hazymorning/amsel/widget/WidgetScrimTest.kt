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

    @Test fun theColourKeepsTheCoversHueAndLightTextReadable() {
        for (cover in listOf(Color.YELLOW, Color.WHITE, Color.rgb(40, 90, 200))) {
            val colour = WidgetScrim.colourOf(filled(cover))
            assertTrue(ColorUtils.calculateContrast(0xFFE6E5DE.toInt(), colour) >= 7.0)
        }
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(WidgetScrim.colourOf(filled(Color.rgb(40, 90, 200))), hsl)
        assertEquals(222f, hsl[0], 2f)
    }

    /** A dark cover shows through clearly; over a light one the colour stays thick enough for light glyphs. */
    @Test fun theFarSideKeepsTheGlyphsReadable() {
        assertEquals(0.3f, WidgetScrim.of(filled(Color.rgb(20, 30, 40))).floor, 0.001f)
        val light = filled(Color.rgb(235, 230, 220))
        val scrim = WidgetScrim.of(light)
        assertTrue(scrim.floor > 0.3f)
        val far = ColorUtils.blendARGB(light.getPixel(0, 0), scrim.colour, scrim.floor) or Color.BLACK
        assertTrue(ColorUtils.calculateContrast(0xFFE6E5DE.toInt(), far) >= 3.0)
    }

    @Test fun theColourIsThickestAtTheWordsAndThinsAcross() {
        val scrim = WidgetScrim(Color.BLUE, 0.4f)
        val left = scrim.fade(left = true)
        assertEquals(224, Color.alpha(left.getPixel(0, 0)))
        assertEquals(102, Color.alpha(left.getPixel(left.width - 1, 0)))
        val right = scrim.fade(left = false)
        assertEquals(224, Color.alpha(right.getPixel(right.width - 1, 0)))
        assertEquals(Color.BLUE, right.getPixel(right.width - 1, 0) or Color.BLACK)
    }

    /** Even where the cover behind the words is white, they keep 4.5:1. */
    @Test fun theWordsStayReadableOverAWhiteCover() {
        val colour = WidgetScrim.colourOf(filled(Color.WHITE))
        val behind = ColorUtils.blendARGB(Color.WHITE, colour, WORDS_SIDE) or Color.BLACK
        assertTrue(ColorUtils.calculateContrast(0xFFE6E5DE.toInt(), behind) >= 4.5)
    }
}
