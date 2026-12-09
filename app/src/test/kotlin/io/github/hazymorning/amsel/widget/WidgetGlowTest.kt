package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetGlowTest {
    private val covers = listOf("album_1", "album_3", "album_7", "album_11", "playlist_4", "podcast_2", "artist_1")

    private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    /** The quiet words, the faintest, keep 4.5:1 anywhere on the glow, by day and at night. */
    @Test fun theWordsReadAllOverTheGlow() {
        for (name in covers) {
            val cover = WidgetSample.cover(name)
            val glow = WidgetGlow.of(cover)
            val ink = WidgetInk.of(
                WidgetStyle.Glow,
                CoverScheme.of(cover),
                DayOrNight(ThemeMode.System, nightNow = false),
            )
            for ((field, night) in listOf(glow.day to false, glow.night to true)) {
                val quiet = ink.quiet.at(night)
                val least = field.pixels().minOf { ColorUtils.calculateContrast(quiet, it) }
                assertTrue("$name ${if (night) "night" else "day"}: $least", least >= 4.5)
            }
        }
    }

    /** Neighbouring pixels differ by little: a field of colour, no edges of the picture left. */
    @Test fun theGlowIsSoft() {
        for (name in covers) {
            val field = WidgetGlow.of(WidgetSample.cover(name)).night
            val pixels = field.pixels()
            var most = 0
            for (y in 0 until field.height) {
                for (x in 1 until field.width) {
                    val a = pixels[y * field.width + x - 1]
                    val b = pixels[y * field.width + x]
                    most = maxOf(most, abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)))
                }
            }
            assertTrue("$name: $most", most <= 6)
        }
    }

    /** The cover's own colours stay: a red cover glows red, not grey. */
    @Test fun theGlowKeepsTheCoversColour() {
        val red = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 30, 40)) }
        for (field in WidgetGlow.of(red).let { listOf(it.day, it.night) }) {
            val middle = field.getPixel(field.width / 2, field.height / 2)
            assertTrue(Integer.toHexString(middle), Color.red(middle) > Color.green(middle) + 8)
        }
    }
}
