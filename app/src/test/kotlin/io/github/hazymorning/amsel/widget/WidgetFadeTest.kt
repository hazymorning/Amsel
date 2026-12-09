package io.github.hazymorning.amsel.widget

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
    /** Solid behind the words, gone at the far side, where the cover shows as it is. */
    @Test fun theColourLiesOnTheWordsAndLeavesTheFarSideClear() {
        val strip = WidgetFade(vertical = false, fromEnd = false, solid = 0.5f, fade = 0.3f).strip()
        assertEquals(1, strip.height)
        val alpha = { share: Float -> Color.alpha(strip.getPixel((share * (strip.width - 1)).toInt(), 0)) }
        assertEquals(255, alpha(0f))
        assertEquals(255, alpha(0.49f))
        assertTrue(alpha(0.65f) in 60..195)
        assertEquals(0, alpha(0.81f))
        assertEquals(0, alpha(1f))
    }

    @Test fun wordsAtTheFootFadeUpwards() {
        val strip = WidgetFade(vertical = true, fromEnd = true, solid = 0.4f, fade = 0.3f).strip()
        assertEquals(1, strip.width)
        assertEquals(0, Color.alpha(strip.getPixel(0, 0)))
        assertEquals(255, Color.alpha(strip.getPixel(0, strip.height - 1)))
    }

    @Test fun nearlyTheSameFadesShareAStrip() {
        val one = WidgetFade(vertical = true, fromEnd = false, solid = 0.401f, fade = 0.3f).strip()
        assertTrue(one === WidgetFade(vertical = true, fromEnd = false, solid = 0.402f, fade = 0.3f).strip())
    }
}
