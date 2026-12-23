package io.github.hazymorning.amsel.playback

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.hazymorning.amsel.data.downloads.DownloadRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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

@OptIn(UnstableApi::class)
private object NoArtwork : BitmapLoader {
    override fun supportsMimeType(mimeType: String) = false

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        Futures.immediateFailedFuture(UnsupportedOperationException())

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        Futures.immediateFailedFuture(UnsupportedOperationException())
}

private object TestGraph : PlaybackGraph {
    private val elapsedRealtime: () -> Long = { 1_000L }
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val speakers = mapOf(
        "kitchen" to snapshot("kitchen", playing = true),
        "office" to snapshot("office", playing = false),
        "phone" to snapshot("phone", playing = false),
        "study" to MutableStateFlow<SpeakerSnapshot?>(
            SpeakerSnapshot(
                name = "study",
                available = true,
                playing = true,
                current = QueueEntry(
                    "study-book",
                    "library://audiobook/2",
                    "Book",
                    "Author",
                    null,
                    270,
                    null,
                    mediaType = "audiobook",
                ),
                canSeek = true,
            ),
        ),
    )

    val targetFlow = MutableStateFlow(PlaybackTarget("kitchen", isPhone = false))
    val playing = mutableListOf<Boolean>()
    val heartFlow = MutableStateFlow<Boolean?>(null)
    var hearts = 0

    var whileBuilding: (() -> Unit)? = null

    fun reset() {
        targetFlow.value = PlaybackTarget("kitchen", isPhone = false)
        playing.clear()
        whileBuilding = null
        heartFlow.value = null
        hearts = 0
    }

    override val heart: StateFlow<Boolean?> get() = heartFlow

    override fun toggleHeart() {
        hearts++
    }

    override val target: StateFlow<PlaybackTarget> get() = targetFlow
    override val sessionTarget: StateFlow<PlaybackTarget> get() = targetFlow
    override val phoneAudible = MutableStateFlow(false)
    override val downloads: DownloadRepository get() = throw UnsupportedOperationException()
    override val downloadPlayer = flowOf<Player?>(null)
    private val commands: SpeakerCommands =
        FakeSpeaker(requireNotNull(speakers.getValue("kitchen").value), emptyList(), elapsedRealtime)
    override val catalog: Catalog = Catalogless
    override val artwork: BitmapLoader = NoArtwork
    override val failures: Flow<CommandFailure> = emptyFlow()

    override fun onServiceCreated() = Unit

    override suspend fun blocked(): BrowseBlockReason? = null

    override suspend fun voiceUri(query: String?, focus: String?): String? = null

    override fun speakerName(playerId: String): String = speakers[playerId]?.value?.name ?: playerId

    override fun onPlayingChanged(playing: Boolean) {
        this.playing += playing
    }

    override suspend fun selectPhone() {
        targetFlow.value = PlaybackTarget("phone", isPhone = true)
    }

    override fun playerFor(target: PlaybackTarget): Player {
        whileBuilding?.invoke()
        whileBuilding = null
        val id = requireNotNull(target.playerId)
        return RemotePlayer(id, speakers.getValue(id), commands, elapsedRealtime, null, {}, scope, { 0 })
    }

    private fun snapshot(id: String, playing: Boolean) = MutableStateFlow<SpeakerSnapshot?>(
        SpeakerSnapshot(
            name = id,
            available = true,
            playing = playing,
            current = QueueEntry("$id-song", "library://track/1", "Song", "Artist", "Album", 200, null),
        ),
    )
}

@RunWith(RobolectricTestRunner::class)
class PlaybackServiceTest {
    private val app = RuntimeEnvironment.getApplication()
    private val launcher = ComponentName(app, "io.github.hazymorning.amsel.MainActivity")
    private lateinit var service: ServiceController<PlaybackService>

    private val session: MediaLibrarySession get() = requireNotNull(PlaybackService.current)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before fun setUp() {
        PlaybackGraph.instance = TestGraph
        TestGraph.reset()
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
        assertEquals(listOf(true), TestGraph.playing)
        TestGraph.targetFlow.value = PlaybackTarget("office", isPhone = false)
        idle()
        // Kitchen played all along: no change of its own says so.
        TestGraph.targetFlow.value = PlaybackTarget("kitchen", isPhone = false)
        idle()
        assertEquals(listOf(true, false, true), TestGraph.playing)
    }

    @Test fun aBookShowsItsSkipsBesidePlayAndMusicTakesThemAway() {
        start()
        assertTrue(session.mediaButtonPreferences.isEmpty())
        TestGraph.targetFlow.value = PlaybackTarget("study", isPhone = false)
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
        TestGraph.targetFlow.value = PlaybackTarget("kitchen", isPhone = false)
        idle()
        assertTrue(session.mediaButtonPreferences.isEmpty())
    }

    @Test fun theNotificationShowsNowPlayingsHeartAndFollowsIt() {
        start()
        assertTrue(session.mediaButtonPreferences.isEmpty())
        TestGraph.heartFlow.value = false
        idle()
        val heart = session.mediaButtonPreferences.single()
        assertEquals(BrowseTree.HEART, heart.sessionCommand)
        assertEquals(CommandButton.ICON_HEART_UNFILLED, heart.icon)
        assertEquals("Like", heart.displayName)
        TestGraph.heartFlow.value = true
        idle()
        assertEquals(CommandButton.ICON_HEART_FILLED, session.mediaButtonPreferences.single().icon)
        assertEquals("Unlike", session.mediaButtonPreferences.single().displayName)
        // A book has no heart, even while one is reported: its skips take the slots.
        TestGraph.targetFlow.value = PlaybackTarget("study", isPhone = false)
        idle()
        assertTrue(session.mediaButtonPreferences.none { it.sessionCommand == BrowseTree.HEART })
        assertEquals(4, session.mediaButtonPreferences.size)
    }

    @Test fun whenTheServiceEndsTheConnectionNoLongerCountsOnItsPlaying() {
        start()
        assertEquals(listOf(true), TestGraph.playing)
        service.destroy()
        destroyed = true
        assertEquals(listOf(true, false), TestGraph.playing)
    }

    @Test fun aSpeakerPickedWhileTheSessionIsBuiltIsNotLost() {
        TestGraph.whileBuilding = { TestGraph.targetFlow.value = PlaybackTarget("office", isPhone = false) }
        start()
        assertEquals("office-song", session.player.currentMediaItem?.mediaId)
    }

    @Test fun aPlayFromTheCarFirstMovesTheSessionToThisPhone() {
        start()
        val done = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope.launch {
            service.get().holdPhone()
            done.complete(Unit)
        }
        idle()
        assertTrue(done.isCompleted)
        assertEquals("phone-song", session.player.currentMediaItem?.mediaId)
        scope.cancel()
    }
}
