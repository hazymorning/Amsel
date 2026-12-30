package io.github.hazymorning.amsel.playback

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

/** Against the real session, asked as Android asks it. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class ExternalRequestTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var service: ServiceController<PlaybackService>
    private val session: MediaLibrarySession get() = requireNotNull(PlaybackService.current)
    private val calls get() = TestPlaybackGraph.calls.toList()

    @Before fun setUp() {
        PlaybackGraph.instance = TestPlaybackGraph
        TestPlaybackGraph.reset()
        installApp(ANDROID_AUTO, AUTO_UID, system = true)
        installApp(SYSTEM_UI, SYSTEM_UI_UID, system = true)
        for ((name, uid) in listOf(BLUETOOTH to BLUETOOTH_UID, OTHER_APP to OTHER_UID)) {
            installApp(name, uid, system = name == BLUETOOTH)
            shadowOf(app).grantPermissions(SystemSession.PID, uid, Manifest.permission.MEDIA_CONTENT_CONTROL)
        }
    }

    @After fun tearDown() {
        service.destroy()
    }

    private fun choose(speaker: String) {
        TestPlaybackGraph.targetFlow.value = PlaybackTarget(speaker, isPhone = speaker == "phone")
        service = Robolectric.buildService(PlaybackService::class.java).create()
        service.get().addSession(session)
        settle()
        TestPlaybackGraph.calls.clear()
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    private fun system() = SystemSession(session)

    private fun start(intent: Intent) {
        service.get().onStartCommand(intent, 0, 1)
        settle()
    }

    private fun key(code: Int) = Intent(Intent.ACTION_MEDIA_BUTTON)
        .setClass(app, PlaybackService::class.java)
        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, code))

    private fun press(code: Int, by: String = BLUETOOTH, uid: Int = BLUETOOTH_UID) {
        system().key(by, uid, code)
        settle()
    }

    @Test fun aPlayKeyThatFindsAmselClosed() {
        choose("office")
        start(key(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun aPlayKeySentToTheSessionsOwnAddress() {
        choose("office")
        start(key(KeyEvent.KEYCODE_MEDIA_PLAY).setData(system().uri))
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun aHeadsetsButtonThatFindsAmselClosed() {
        choose("office")
        start(key(KeyEvent.KEYCODE_HEADSETHOOK))
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun aPlayKeyFromTheCarsBluetooth() {
        choose("office")
        press(KeyEvent.KEYCODE_MEDIA_PLAY)
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun aKeyThatTheLockScreenPassesOn() {
        choose("office")
        press(KeyEvent.KEYCODE_MEDIA_PLAY, SYSTEM_UI, SYSTEM_UI_UID)
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun aPlayFromAndroidAuto() {
        choose("office")
        system().play(ANDROID_AUTO, AUTO_UID)
        settle()
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun aPlayFromAndroidAutoWithASpeakerChosenThatHoldsNothing() {
        choose("bedroom")
        system().play(ANDROID_AUTO, AUTO_UID)
        settle()
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun aPlayFromAndroidAutoWhileTheChosenSpeakerPlays() {
        choose("kitchen")
        system().play(ANDROID_AUTO, AUTO_UID)
        settle()
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun anAlbumPickedInTheCar() {
        choose("kitchen")
        system().playItem(ANDROID_AUTO, AUTO_UID, "library://album/7")
        settle()
        assertEquals(listOf("leave_group on phone", "play_media library://album/7 on phone"), calls)
    }

    @Test fun aVoicePlayThatNamesNothing() {
        choose("office")
        system().playSearch(ANDROID_AUTO, AUTO_UID, "")
        settle()
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun aPlayFromAnotherApp() {
        choose("office")
        system().play(OTHER_APP, OTHER_UID)
        settle()
        assertEquals(PHONE_PLAYS, calls)
    }

    @Test fun nothingElseFromOutsideReachesTheChosenSpeaker() {
        choose("study")
        system().pause(ANDROID_AUTO, AUTO_UID)
        for (code in listOf(
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND,
        )) {
            press(code)
        }
        assertEquals(emptyList<String>(), calls)
        assertEquals("study", TestPlaybackGraph.targetFlow.value.playerId)
    }

    @Test fun whatThisPhonePlaysBehindTheChosenSpeakerObeysTheCar() {
        choose("kitchen")
        TestPlaybackGraph.phone.value = songOn("phone", playing = true)
        TestPlaybackGraph.phoneAudible.value = true
        press(KeyEvent.KEYCODE_MEDIA_NEXT)
        assertEquals(listOf("leave_group on phone", "next on phone"), calls)
    }

    @Test fun aHeadsetsClickStartsAndASecondPauses() {
        choose("phone")
        press(KeyEvent.KEYCODE_HEADSETHOOK)
        TestPlaybackGraph.phone.value = songOn("phone", playing = true)
        settle()
        press(KeyEvent.KEYCODE_HEADSETHOOK)
        assertEquals(PHONE_PLAYS + listOf("leave_group on phone", "pause on phone"), calls)
    }

    @Test fun theMediaCardReachesTheChosenSpeaker() {
        choose("office")
        system().play(SYSTEM_UI, SYSTEM_UI_UID)
        settle()
        assertEquals(listOf("play on office"), calls)
    }

    @Test fun theNotificationsButtonsReachTheChosenSpeaker() {
        choose("kitchen")
        val notification = requireNotNull(
            app.getSystemService(NotificationManager::class.java).activeNotifications.singleOrNull(),
        ).notification
        val pause = notification.actions.single { it.title == "Pause" }
        start(shadowOf(pause.actionIntent).savedIntent)
        assertEquals(listOf("pause on kitchen"), calls)
    }

    @Test fun theWidgetsPlayReachesTheChosenSpeakerAlsoWithAmselClosed() {
        TestPlaybackGraph.targetFlow.value = PlaybackTarget("office", isPhone = false)
        service = Robolectric.buildService(PlaybackService::class.java, OwnPress.play(app)).create().startCommand(0, 1)
        settle()
        assertEquals(listOf("play on office"), calls)
    }

    @Test fun amselsScreensReachTheChosenSpeaker() {
        choose("office")
        val connecting = MediaController.Builder(app, session.token).buildAsync()
        settle()
        val controller = connecting.get()
        controller.play()
        settle()
        controller.release()
        assertEquals(listOf("play on office"), calls)
    }

    private companion object {
        val PHONE_PLAYS = listOf("leave_group on phone", "play on phone")
        const val BLUETOOTH = "com.android.bluetooth"
        const val BLUETOOTH_UID = 1_002
        const val SYSTEM_UI = "com.android.systemui"
        const val SYSTEM_UI_UID = 10_050
        const val ANDROID_AUTO = "com.google.android.projection.gearhead"
        const val AUTO_UID = 10_150
        const val OTHER_APP = "org.example.widget"
        const val OTHER_UID = 10_300
    }
}
