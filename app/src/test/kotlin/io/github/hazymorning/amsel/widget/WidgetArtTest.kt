package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetArtTest {
    private fun filled(color: Int, width: Int = 300, height: Int = 300) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test fun aButtonsCoverHasCorners() {
        val thumb = WidgetArt.shaped(filled(Color.RED), px = 84, density = 3f)
        assertEquals(0, Color.alpha(thumb.getPixel(0, 0)))
        assertEquals(255, Color.alpha(thumb.getPixel(42, 42)))
    }

    @Test fun aPlayButtonsCoverFillsItsCell() {
        val stripes = filled(Color.RED).apply {
            for (x in 0 until 30) for (y in 0 until height) setPixel(x, y, Color.BLUE)
        }
        val face = WidgetArt.shaped(stripes, px = 132, density = 3f, height = 168)
        assertEquals(132, face.width)
        assertEquals(168, face.height)
        assertEquals(0, Color.alpha(face.getPixel(0, 0)))
        assertEquals(255, Color.alpha(face.getPixel(66, 2)))
        assertEquals(255, Color.alpha(face.getPixel(2, 84)))
        // The blue stripe at the source's left edge is cropped away.
        assertEquals(Color.RED, face.getPixel(4, 84))
    }

    /** Dots in one ink, strong where the cover is dark by day, where it is light at night. */
    @Test fun aDottedCoverFollowsTheCoversLight() {
        val halves = filled(Color.WHITE).apply {
            for (x in 0 until 150) for (y in 0 until height) setPixel(x, y, Color.BLACK)
        }
        val ink = Color.rgb(25, 26, 23)
        fun strength(dots: Bitmap, xs: IntRange) =
            xs.sumOf { x -> (0 until dots.height).sumOf { Color.alpha(dots.getPixel(x, it)) } }
        val day = WidgetArt.dotted(halves, px = 144, density = 3f, ink = ink, dark = true)
        assertEquals(0, Color.alpha(day.getPixel(0, 0)))
        assertTrue(strength(day, 0 until 72) > 2 * strength(day, 72 until 144))
        val night = WidgetArt.dotted(halves, px = 144, density = 3f, ink = Color.WHITE, dark = false)
        assertTrue(strength(night, 72 until 144) > 2 * strength(night, 0 until 72))
    }

    @Test fun anEmptyCoverHasTheCoversShape() {
        val blank = WidgetArt.blank(px = 144, density = 3f)
        assertEquals(0, Color.alpha(blank.getPixel(0, 0)))
        assertEquals(Color.WHITE, blank.getPixel(72, 72))
    }
}
