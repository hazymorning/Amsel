package io.github.hazymorning.amsel.playback

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class MediaButtonTest {
    private val app = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val book = QueueEntry(
        "b1",
        "library://audiobook/2",
        "The Lantern Road",
        "Ada Quill",
        null,
        270,
        null,
        mediaType = "audiobook",
        chapterStartsMs = listOf(0L, 90_000L, 180_000L),
    )
    private val song = QueueEntry("s1", "library://track/7", "Blue Hour", "Ada Quill", null, 200, null)
    private val speaker = FakeSpeaker(
        SpeakerSnapshot(
            name = "Kitchen",
            available = true,
            playing = true,
            current = book,
            elapsedSeconds = 100.0,
            elapsedAtMs = 0,
            canSeek = true,
            canSkip = true,
        ),
        listOf(book),
    ) { 0L }
    private val player = RemotePlayer(
        "kitchen",
        speaker.snapshots,
        speaker,
        { 0L },
        local = null,
        onCommandFailed = {},
        appScope = scope,
    )
    private val tree = BrowseTree(
        Catalogless,
        scope,
        app::getString,
        "Amsel",
        CarArtwork(app),
        CarDetector(app.packageManager),
        { true },
        { null },
        { _, _ -> null },
        openApp = null,
        onHeart = {},
    )
    private val session = MediaLibrarySession.Builder(app, player, tree).build()
    private val earbuds = controllerOf("com.android.bluetooth", BLUETOOTH_UID)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun pastDoubleTap() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    private fun press(keyCode: Int, by: MediaSession.ControllerInfo = earbuds): Boolean {
        fun event(action: Int) = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(
            Intent.EXTRA_KEY_EVENT,
            KeyEvent(action, keyCode),
        )
        val down = tree.onMediaButtonEvent(session, by, event(KeyEvent.ACTION_DOWN))
        val up = tree.onMediaButtonEvent(session, by, event(KeyEvent.ACTION_UP))
        assertEquals(down, up)
        return down
    }

    @After fun tearDown() {
        session.release()
        player.release()
        scope.cancel()
    }

    @Test fun earbudsStepThroughABookBySeconds() {
        assertTrue(press(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertTrue(press(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        idle()
        assertEquals(listOf("seek:130", "seek:115"), speaker.calls)
    }

    @Test fun aHeadsetsDoubleClickSkipsForwardInABook() {
        assertTrue(press(KeyEvent.KEYCODE_HEADSETHOOK))
        assertTrue(press(KeyEvent.KEYCODE_HEADSETHOOK))
        pastDoubleTap()
        assertEquals(listOf("seek:130"), speaker.calls)
    }

    @Test fun aSingleClickPausesOnceNoSecondFollows() {
        assertTrue(press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        idle()
        assertTrue(speaker.calls.isEmpty())
        pastDoubleTap()
        assertEquals(listOf("pause"), speaker.calls)
    }

    @Test fun theNotificationsChapterButtonsAndMusicKeepTheirSteps() {
        val notification = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName,
            0,
            Process.myUid(),
            MediaLibraryInfo.VERSION_INT,
            0,
            true,
            Bundle().apply { putBoolean(NOTIFICATION_HINT, true) },
            true,
        )
        assertFalse(press(KeyEvent.KEYCODE_MEDIA_NEXT, notification))
        speaker.push { it.copy(current = song) }
        idle()
        assertFalse(press(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertFalse(press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        idle()
        assertTrue(speaker.calls.isEmpty())
    }

    private companion object {
        const val BLUETOOTH_UID = 1_002
        const val NOTIFICATION_HINT = "androidx.media3.session.MediaNotificationManager"
    }
}
