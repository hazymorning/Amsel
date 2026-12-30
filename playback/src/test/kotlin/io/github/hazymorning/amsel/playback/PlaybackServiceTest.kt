package io.github.hazymorning.amsel.playback

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

@RunWith(RobolectricTestRunner::class)
class PlaybackServiceTest {
    private val app = RuntimeEnvironment.getApplication()
    private val launcher = ComponentName(app, "io.github.hazymorning.amsel.MainActivity")
    private lateinit var service: ServiceController<PlaybackService>

    private val session: MediaLibrarySession get() = requireNotNull(PlaybackService.current)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before fun setUp() {
        PlaybackGraph.instance = TestPlaybackGraph
        TestPlaybackGraph.reset()
        shadowOf(app.packageManager).addActivityIfNotPresent(launcher)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            launcher,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }

    private fun start() {
        service = Robolectric.buildService(PlaybackService::class.java).create()
        idle()
    }

    private var destroyed = false

    @After fun tearDown() {
        if (!destroyed) service.destroy()
    }

    @Test fun tappingTheNotificationOpensAmsel() {
        start()
        val activity = shadowOf(session.sessionActivity).savedIntent
        assertEquals(launcher, activity.component)
    }

    @Test fun theConnectionHearsWhatTheNewSpeakerIsDoingOnEverySwap() {
        start()
        assertEquals(listOf(true), TestPlaybackGraph.playing)
        TestPlaybackGraph.targetFlow.value = PlaybackTarget("office", isPhone = false)
        idle()
        // Kitchen played all along: no change of its own says so.
        TestPlaybackGraph.targetFlow.value = PlaybackTarget("kitchen", isPhone = false)
        idle()
        assertEquals(listOf(true, false, true), TestPlaybackGraph.playing)
    }

    @Test fun aBookShowsItsSkipsBesidePlayAndMusicTakesThemAway() {
        start()
        assertTrue(session.mediaButtonPreferences.isEmpty())
        TestPlaybackGraph.targetFlow.value = PlaybackTarget("study", isPhone = false)
        idle()
        val buttons = session.mediaButtonPreferences
        assertEquals(
            listOf(
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SEEK_TO_NEXT,
            ),
            buttons.map { it.playerCommand },
        )
        assertEquals(
            listOf(
                CommandButton.SLOT_BACK_SECONDARY,
                CommandButton.SLOT_BACK,
                CommandButton.SLOT_FORWARD,
                CommandButton.SLOT_FORWARD_SECONDARY,
            ),
            buttons.map { it.slots.get(0) },
        )
        TestPlaybackGraph.targetFlow.value = PlaybackTarget("kitchen", isPhone = false)
        idle()
        assertTrue(session.mediaButtonPreferences.isEmpty())
    }

    @Test fun theNotificationShowsNowPlayingsHeartAndFollowsIt() {
        start()
        assertTrue(session.mediaButtonPreferences.isEmpty())
        TestPlaybackGraph.heartFlow.value = false
        idle()
        val heart = session.mediaButtonPreferences.single()
        assertEquals(BrowseTree.HEART, heart.sessionCommand)
        assertEquals(CommandButton.ICON_HEART_UNFILLED, heart.icon)
        assertEquals("Like", heart.displayName)
        TestPlaybackGraph.heartFlow.value = true
        idle()
        assertEquals(CommandButton.ICON_HEART_FILLED, session.mediaButtonPreferences.single().icon)
        assertEquals("Unlike", session.mediaButtonPreferences.single().displayName)
        // A book has no heart, even while one is reported: its skips take the slots.
        TestPlaybackGraph.targetFlow.value = PlaybackTarget("study", isPhone = false)
        idle()
        assertTrue(session.mediaButtonPreferences.none { it.sessionCommand == BrowseTree.HEART })
        assertEquals(4, session.mediaButtonPreferences.size)
    }

    @Test fun whenTheServiceEndsTheConnectionNoLongerCountsOnItsPlaying() {
        start()
        assertEquals(listOf(true), TestPlaybackGraph.playing)
        service.destroy()
        destroyed = true
        assertEquals(listOf(true, false), TestPlaybackGraph.playing)
    }

    @Test fun aSpeakerPickedWhileTheSessionIsBuiltIsNotLost() {
        val office = PlaybackTarget("office", isPhone = false)
        TestPlaybackGraph.whileBuilding = { TestPlaybackGraph.targetFlow.value = office }
        start()
        assertEquals("office-song", session.player.currentMediaItem?.mediaId)
    }
}
