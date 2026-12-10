package io.github.hazymorning.amsel.widget

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.amsel.ui.navigation.DeepLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetOpensTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun aTapOpensNowPlayingOnlyWhileAmselsSpeakerPlays() {
        val playing = WidgetSample.music
        assertTrue(playing.opensNowPlaying(followsAmsel = true, amsels = "kitchen"))
        assertTrue(playing.opensNowPlaying(followsAmsel = false, amsels = "kitchen"))
        assertFalse(playing.copy(playing = false).opensNowPlaying(followsAmsel = true, amsels = "kitchen"))
        assertFalse(playing.opensNowPlaying(followsAmsel = false, amsels = "bedroom"))
        assertFalse(WidgetSample.idle.opensNowPlaying(followsAmsel = true, amsels = "bedroom"))
    }

    @Test fun theWidgetAndItsTileOpenWhatTheyAreTold() {
        for (size in listOf(WidgetSample.card, WidgetSample.tile)) {
            val setup = WidgetSetup(slots = if (size == WidgetSample.tile) emptyList() else DefaultSlots)
            assertEquals(size.toString(), DeepLink.NowPlaying.link, tapped(setup, size, nowPlaying = true))
            assertEquals(size.toString(), null, tapped(setup, size, nowPlaying = false))
        }
    }

    /** The link the activity opened with: null opens Amsel as it stands. */
    private fun tapped(setup: WidgetSetup, size: SizeF, nowPlaying: Boolean): Uri? {
        val views = WidgetViews(context)
        val fit = views.fit(size.width, size.height, WidgetKind.NowPlaying, setup, WidgetSample.music)
        val widget = views.build(1, setup, WidgetSample.music, listOf(fit), WidgetBitmaps(), false, true, nowPlaying)
            .apply(context, FrameLayout(context))
        widget.findViewById<View>(android.R.id.background).performClick()
        val app = shadowOf(context as Application)
        return app.nextStartedActivity.data
    }
}
