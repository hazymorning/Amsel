package io.github.hazymorning.amsel.playback

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import io.github.hazymorning.amsel.data.downloads.AbsAccount
import io.github.hazymorning.amsel.data.downloads.AbsAccountStore
import io.github.hazymorning.amsel.data.downloads.AbsClient
import io.github.hazymorning.amsel.data.downloads.DownloadFile
import io.github.hazymorning.amsel.data.downloads.DownloadManifest
import io.github.hazymorning.amsel.data.downloads.DownloadRepository
import io.github.hazymorning.amsel.data.downloads.DownloadStore
import io.github.hazymorning.amsel.data.downloads.LocalProgress
import io.github.hazymorning.amsel.data.downloads.NetworkState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class LocalPlaybackTest {
    private object SignedOut : AbsAccountStore {
        override val account = MutableStateFlow<AbsAccount?>(null)

        override suspend fun refreshToken(): String? = null

        override suspend fun save(account: AbsAccount, refreshToken: String) = Unit

        override suspend fun saveRefreshToken(token: String) = Unit

        override suspend fun clear() = Unit
    }

    private object AtHome : NetworkState {
        override val online = MutableStateFlow(true)
        override val unmetered = MutableStateFlow(true)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val abs = AbsClient(OkHttpClient(), SignedOut, reachesHome = { true })
    private val root = Files.createTempDirectory("downloads").toFile()
    private val store = DownloadStore(root)
    private val downloads = DownloadRepository(abs, store, AtHome, MutableStateFlow(true), { null }, {})
    private val streamed = mutableListOf<PlayRequest>()
    private val local =
        LocalPlayback(RuntimeEnvironment.getApplication(), downloads, abs, MutableStateFlow(null), scope) {
            streamed += it
        }

    private val file = DownloadFile("1", "001.wav", 44 + BYTES, 0.0, SECONDS.toDouble())
    private val player: Player by lazy { checkNotNull(runBlocking { local.player.first() }) }

    @Before fun aDownloadedBook() {
        val manifest = DownloadManifest(
            BOOK,
            "book1",
            title = "Das dicke Buch",
            mediaType = "audiobook",
            durationSec = SECONDS.toDouble(),
            files = listOf(file),
            complete = true,
        )
        store.save(manifest)
        writeAudio()
        downloads.load()
    }

    @After fun close() {
        local.stop()
        scope.cancel()
        root.deleteRecursively()
    }

    /** Silence, in the plainest format. */
    private fun writeAudio() {
        val audio = ByteBuffer.allocate(44 + BYTES.toInt()).order(ByteOrder.LITTLE_ENDIAN)
        audio.put("RIFF".toByteArray()).putInt(36 + BYTES.toInt()).put("WAVEfmt ".toByteArray()).putInt(16)
        audio.putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
        audio.put("data".toByteArray()).putInt(BYTES.toInt())
        store.file(BOOK, file).writeBytes(audio.array())
    }

    private fun until(done: () -> Boolean) {
        val end = System.nanoTime() + WAIT_NS
        while (!done() && System.nanoTime() < end) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(10))
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(1)
        }
        assertTrue(done())
    }

    private fun pick(uri: String) {
        val item = MediaItem.Builder().setMediaId(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Picked").build()).build()
        player.setMediaItems(listOf(item), 0, 0)
        player.prepare()
    }

    @Test fun aBookBroughtFromASpeakerPlaysOnAfterAPause() {
        local.play(BOOK, startMs = 2_000)
        until { player.playWhenReady }

        player.pause()
        player.play()
        until { player.playWhenReady }

        player.pause()
        local.play(BOOK)
        until { player.playWhenReady }
    }

    @Test fun whereABookBroughtFromASpeakerStopsIsKept() {
        local.play(BOOK, startMs = 2_000)
        until { player.playWhenReady }
        local.stop()
        until { downloads.progress(BOOK) != null }
        assertEquals(2.0, checkNotNull(downloads.progress(BOOK)).seconds, 1.0)
    }

    @Test fun aPauseWhileItsPlaceIsLookedUpHolds() {
        downloads.saveProgress(BOOK, LocalProgress(3.0, updatedAt = 1))
        local.play(BOOK)
        player.pause()
        until { player.currentPosition == 3_000L }
        assertFalse(player.playWhenReady)
    }

    @Test fun aFinishedBookStartsOver() {
        local.play(BOOK, startMs = SECONDS * 1_000L)
        until { player.playbackState == Player.STATE_ENDED }
        player.play()
        assertEquals(0, player.currentPosition)
        assertTrue(player.playWhenReady)
    }

    @Test fun aBookThatFailedToPlayIsTriedAgain() {
        store.file(BOOK, file).delete()
        local.play(BOOK, startMs = 0)
        until { player.playerError != null }
        writeAudio()
        player.play()
        assertNull(player.playerError)
        until { player.duration == SECONDS * 1_000L }
    }

    @Test fun whatACarPicksPlaysInsteadOfThePausedBook() {
        local.play(BOOK, startMs = 2_000)
        player.pause()
        pick(ALBUM)
        assertEquals("it waits for play", emptyList<PlayRequest>(), streamed)

        player.play()
        assertEquals(listOf(PlayRequest("", listOf(ALBUM), title = "Picked")), streamed)
        assertNull(local.now.value)
    }

    @Test fun theBookOnThePhonePickedInTheCarGoesOn() {
        local.play(BOOK, startMs = 2_000)
        player.pause()
        pick(BOOK)
        player.play()
        until { player.playWhenReady }
        assertEquals(emptyList<PlayRequest>(), streamed)
        assertTrue(player.currentPosition >= 2_000)
    }

    private companion object {
        const val BOOK = "library://audiobook/3"
        const val ALBUM = "library://album/1"
        const val SECONDS = 5
        const val RATE = 8_000
        const val BYTES = SECONDS * RATE * 2L
        const val WAIT_NS = 20_000_000_000L
    }
}
