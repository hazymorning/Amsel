package io.github.hazymorning.amsel.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
class CoverSchemeTest {
    private fun filled(color: Int) = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun cover(name: String): Bitmap =
        checkNotNull(javaClass.classLoader?.getResourceAsStream("covers/$name.jpg")?.use(BitmapFactory::decodeStream))

    private fun lab(argb: Int) = DoubleArray(3).also { ColorUtils.colorToLAB(argb, it) }

    private fun tone(argb: Int) = lab(argb)[0]

    @Test fun everyColourStandsAtItsTone() {
        val covers = listOf(Color.WHITE, Color.BLACK, Color.YELLOW, Color.BLUE, Color.rgb(200, 30, 40))
        for (scheme in covers.map { CoverScheme.of(filled(it)) } + CoverScheme.of(cover("album_1"))) {
            assertEquals(90.0, tone(scheme.play), 0.6)
            assertEquals(80.0, tone(scheme.pressed), 0.6)
            assertEquals(10.0, tone(scheme.onPlay), 0.6)
            assertEquals(95.0, tone(scheme.words), 0.6)
            assertEquals(80.0, tone(scheme.quiet), 0.6)
            assertEquals(30.0, tone(scheme.deep), 0.6)
        }
    }

    @Test fun aGreyCoverGivesGreys() {
        val scheme = CoverScheme.of(filled(Color.rgb(120, 120, 120)))
        for (colour in listOf(scheme.play, scheme.deep, scheme.words)) {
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
            val scheme = CoverScheme.of(cover(name))
            for ((ours, theirs) in listOf(scheme.play, scheme.deep).zip(colours)) {
                val apart = ColorUtils.distanceEuclidean(lab(ours), lab(theirs.toInt()))
                assertTrue("$name: ${Integer.toHexString(ours)}", apart < 5.0)
            }
        }
    }

    /** From tone 6 to 35 of the cover's colour, so the quiet words keep 4.5:1 on all of it. */
    @Test fun aTintedCoverKeepsTheQuietWordsReadable() {
        val cover = cover("album_1")
        val scheme = CoverScheme.of(cover)
        val tinted = scheme.tinted(cover)
        val pixels = IntArray(tinted.width * tinted.height)
        tinted.getPixels(pixels, 0, tinted.width, 0, 0, tinted.width, tinted.height)
        assertEquals(6.0, pixels.minOf(::tone), 0.6)
        assertEquals(35.0, pixels.maxOf(::tone), 0.6)
        assertTrue(ColorUtils.calculateContrast(scheme.quiet, pixels.maxBy(::tone)) >= 4.5)
    }
}
