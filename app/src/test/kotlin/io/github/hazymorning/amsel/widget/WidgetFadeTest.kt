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
class WidgetFadeTest {
    private fun Bitmap.alphaAt(x: Float, y: Float) =
        Color.alpha(getPixel((x * (width - 1)).toInt(), (y * (height - 1)).toInt()))

    /** Nearly solid at the words' corner, easing over the whole widget to a trace at the far one. */
    @Test fun theColourCrossesTheWholeWidgetFromTheWordsCorner() {
        val mask = WidgetFade(fromRight = false, fromBottom = false).mask()
        val near = mask.alphaAt(0f, 0f)
        val middle = mask.alphaAt(0.5f, 0.5f)
        val far = mask.alphaAt(1f, 1f)
        assertTrue(near >= 235)
        assertTrue(middle in 120..170)
        assertTrue(far in 30..50)
        assertEquals(mask.alphaAt(1f, 0f), mask.alphaAt(0f, 1f), 2)
        assertTrue(mask.alphaAt(0.25f, 0.25f) in (middle + 1) until near)
        assertTrue(mask.alphaAt(0.75f, 0.75f) in (far + 1) until middle)
    }

    @Test fun wordsAtTheFootOrTheEndTurnIt() {
        val foot = WidgetFade(fromRight = false, fromBottom = true).mask()
        assertTrue(foot.alphaAt(0f, 1f) > foot.alphaAt(1f, 0f))
        val end = WidgetFade(fromRight = true, fromBottom = false).mask()
        assertTrue(end.alphaAt(1f, 0f) > end.alphaAt(0f, 1f))
    }

    @Test fun everyWidgetSharesItsMask() {
        assertTrue(WidgetFade(true, false).mask() === WidgetFade(true, false).mask())
    }

    /** Before Android 12 the cover is toned as the tints would blend it: black lifted by day, white dimmed at night. */
    @Test fun aTonedCoverMatchesTheTints() {
        val cover = Bitmap.createBitmap(intArrayOf(Color.BLACK, Color.WHITE), 2, 1, Bitmap.Config.ARGB_8888)
        val ground = 0xFFD8E2FF.toInt()
        val day = WidgetFade.toned(cover, WidgetFade.lift(ground), Color.TRANSPARENT)
        assertClose(WidgetFade.lift(ground), day.getPixel(0, 0))
        assertClose(Color.WHITE, day.getPixel(1, 0))
        val night = WidgetFade.toned(cover, Color.TRANSPARENT, WidgetFade.dim)
        assertClose(Color.BLACK, night.getPixel(0, 0))
        assertClose(WidgetFade.dim, night.getPixel(1, 0))
    }

    private fun assertClose(expected: Int, actual: Int) {
        for (shift in listOf(16, 8, 0)) {
            assertEquals(expected shr shift and 0xFF, actual shr shift and 0xFF, 1)
        }
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Int) =
        assertTrue("$actual is not within $delta of $expected", kotlin.math.abs(expected - actual) <= delta)
}
