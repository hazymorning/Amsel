package io.github.hazymorning.amsel.playback

import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import io.github.hazymorning.amsel.api.MaConnectionException
import io.github.hazymorning.amsel.api.MediaItemImage
import java.time.Duration
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class BrowseTreeTest {
    private val app = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val items = mutableListOf(MediaItem.Builder().setMediaId("library://album/7").build())
    private val speaker = FakeSpeaker(
        SpeakerSnapshot("Kitchen", available = true, playing = false),
        emptyList(),
    ) { 0L }
    private val player = speaker.player(scope)
    private val held = MutableStateFlow<PlaybackTarget?>(PlaybackTarget("kitchen", isPhone = false))
    private var session: MediaLibrarySession? = null

    private fun tree(
        catalog: Catalog,
        blocked: suspend () -> BrowseBlockReason? = { null },
        voiceUri: suspend (String?, String?) -> String? = { _, _ -> null },
        onHeart: () -> Unit = {},
    ) = BrowseTree(
        app,
        catalog,
        scope,
        ExternalRequestHandler(app.packageManager, TestPlaybackGraph, held, standInItem(app), scope) { session },
        blocked,
        voiceUri,
        openApp = null,
        onHeart = onHeart,
    )

    private fun sessionFor(tree: BrowseTree) = MediaLibrarySession.Builder(app, player, tree).build().also {
        session = it
    }

    private fun controller(packageName: String) = controllerOf(packageName, AUTO_UID)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before fun setUp() {
        TestPlaybackGraph.reset()
        installApp(ANDROID_AUTO, AUTO_UID, system = true)
    }

    @After fun tearDown() {
        session?.release()
        player.release()
        scope.cancel()
    }

    @Test fun aPlayFromAndroidAutoWaitsForThisPhone() {
        val tree = tree(Catalogless)
        val result = tree.onSetMediaItems(sessionFor(tree), controller(ANDROID_AUTO), items, 0, 0)
        idle()
        assertTrue(TestPlaybackGraph.target.value.isPhone)
        assertFalse(result.isDone)
        held.value = TestPlaybackGraph.target.value
        idle()
        assertEquals(items, result.get().mediaItems)
    }

    @Test fun aPlayFromAndroidAutoThePhoneCannotTakeGoesNowhere() {
        val tree = tree(Catalogless)
        val result = tree.onSetMediaItems(sessionFor(tree), controller(ANDROID_AUTO), items, 0, 0)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        assertTrue(result.isDone)
        assertThrows(ExecutionException::class.java) { result.get() }
    }

    @Test fun aPlayFromAmselGoesToTheSelectedSpeaker() {
        val tree = tree(Catalogless)
        val amsel = controllerOf(app.packageName, Process.myUid())
        val result = tree.onSetMediaItems(sessionFor(tree), amsel, items, 0, 0)
        idle()
        assertEquals("kitchen", TestPlaybackGraph.target.value.playerId)
        assertEquals(items, result.get().mediaItems)
    }

    private fun BrowseTree.children(parentId: String): List<MediaItem> {
        val result = onGetChildren(requireNotNull(session), controller(ANDROID_AUTO), parentId, 0, 10, null)
        idle()
        return result.get().value.orEmpty()
    }

    private fun List<MediaItem>.titles() = map { it.mediaMetadata.title.toString() }

    @Test fun theRootAnswersBeforeTheSessionIsKnown() {
        // The car stands still until it has the root.
        val tree = tree(Catalogless, blocked = { awaitCancellation() })
        sessionFor(tree)
        assertTrue(tree.onGetLibraryRoot(requireNotNull(session), controller(ANDROID_AUTO), null).isDone)
    }

    @Test fun withNoOneSignedInTheCarSaysSoAtOnce() {
        val tree = tree(Catalogless, blocked = { BrowseBlockReason.SignIn })
        sessionFor(tree)
        val result = tree.onGetChildren(requireNotNull(session), controller(ANDROID_AUTO), BrowseIds.ROOT, 0, 10, null)
        idle()
        val error = requireNotNull(result.get().sessionError)
        assertEquals(SessionError.ERROR_SESSION_AUTHENTICATION_EXPIRED, error.code)
        assertEquals("When it’s safe, sign in on your phone", error.message)
    }

    @Test fun aVoicePlayWithNoOneSignedInSaysSoAtOnce() {
        val tree = tree(Catalogless, blocked = { BrowseBlockReason.SignIn })
        val session = sessionFor(tree)
        val spoken = MediaItem.Builder()
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("blue").build())
            .build()
        val result = tree.onAddMediaItems(session, controller(ANDROID_AUTO), mutableListOf(spoken))
        idle()
        val error = runCatching { result.get() }.exceptionOrNull()?.cause
        assertEquals("When it’s safe, sign in on your phone", error?.message)
    }

    @Test fun aVoicePlayPlaysWhatTheGraphDecides() {
        val asked = mutableListOf<String?>()
        val tree = tree(Catalogless, voiceUri = { query, _ ->
            asked += query
            query?.let { "library://album/3" }
        })
        val session = sessionFor(tree)
        val named = MediaItem.Builder()
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("blue").build())
            .build()
        val found = tree.onAddMediaItems(session, controller(ANDROID_AUTO), mutableListOf(named))
        // Nothing named and the speaker holding something: the empty item passes, and play() resumes it.
        val nothingNamed = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().build()).build()
        val carriesOn = tree.onAddMediaItems(session, controller(ANDROID_AUTO), mutableListOf(nothingNamed))
        idle()
        assertEquals(listOf("blue", null), asked)
        assertEquals("library://album/3", found.get().single().mediaId)
        assertEquals(listOf(nothingNamed), carriesOn.get())
    }

    @Test fun aVoicePlayThatFindsNothingSaysSo() {
        val tree = tree(Catalogless, voiceUri = { _, _ -> throw NoSuchElementException() })
        val session = sessionFor(tree)
        val spoken = MediaItem.Builder()
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("blue").build())
            .build()
        val result = tree.onAddMediaItems(session, controller(ANDROID_AUTO), mutableListOf(spoken))
        idle()
        assertTrue(runCatching { result.get() }.exceptionOrNull()?.cause is NoSuchElementException)
    }

    @Test fun aLibraryReadThatFailsTellsTheCarWhy() {
        val unreachable = object : Catalog by Catalogless {
            override suspend fun library(tab: String, offset: Int, limit: Int): List<BrowseNode> =
                throw MaConnectionException("Not connected")
        }
        val tree = tree(unreachable)
        val session = sessionFor(tree)
        val result = tree.onGetChildren(session, controller(ANDROID_AUTO), BrowseIds.ALBUMS, 0, 10, null)
        idle()
        assertEquals("Can’t reach Music\u00A0Assistant", result.get().sessionError?.message)
    }

    @Test fun theCarBrowsesButIsNotOfferedASearchTheTreeCannotAnswer() {
        val tree = tree(Catalogless)
        val session = sessionFor(tree)
        val commands = tree.onConnectAsync(session, controller(ANDROID_AUTO)).get().availableSessionCommands
        assertTrue(commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN))
        assertFalse(commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH))
    }

    @Test fun theHeartBesideTheControlsLikesWhatPlays() {
        var hearts = 0
        val tree = tree(Catalogless, onHeart = { hearts++ })
        val session = sessionFor(tree)
        val car = controller(ANDROID_AUTO)
        assertTrue(tree.onConnectAsync(session, car).get().availableSessionCommands.contains(BrowseTree.HEART))
        val result = tree.onCustomCommand(session, car, BrowseTree.HEART, Bundle.EMPTY).get()
        assertEquals(SessionResult.RESULT_SUCCESS, result.resultCode)
        assertEquals(1, hearts)
        // An untrusted app may not like things on the user's behalf.
        val stranger = controller("com.example.widget")
        assertFalse(tree.onConnectAsync(session, stranger).get().availableSessionCommands.contains(BrowseTree.HEART))
    }

    @Test fun theTabsReadTheirTitlesFromResources() {
        val tree = tree(Catalogless)
        sessionFor(tree)
        assertEquals(
            listOf("Recently played", "Playlists", "Albums", "Artists"),
            tree.children(BrowseIds.ROOT).titles(),
        )
    }

    @Test fun withBooksOrPodcastsTheFourthTabIsTheLibrary() {
        val tree = tree(Shelf)
        sessionFor(tree)
        assertEquals(
            listOf("Recently played", "Playlists", "Albums", "Library"),
            tree.children(BrowseIds.ROOT).titles(),
        )
        assertEquals(listOf("Artists", "Audiobooks"), tree.children(BrowseIds.LIBRARY).titles())
    }

    @Test fun recentlyPlayedOpensWithWhatToContinue() {
        val tree = tree(Shelf)
        sessionFor(tree)
        val (book, album) = tree.children(BrowseIds.RECENT).map { it.mediaMetadata }
        val extras = requireNotNull(book.extras)
        assertEquals("Continue listening", extras.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE))
        assertEquals(
            MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED,
            extras.getInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS),
        )
        assertEquals(0.4, extras.getDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE), 0.0)
        assertEquals(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK, book.mediaType)
        assertEquals("Music", album.extras?.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE))
        // The car reads artwork only through the app's provider.
        assertEquals(Uri.parse("content://${app.packageName}.artwork/c0ffee"), album.artworkUri)
    }

    @Test fun aPageNeverHoldsMoreThanTheBrowserAskedFor() {
        val tree = tree(Shelf)
        val session = sessionFor(tree)
        val recent = tree.onGetChildren(session, controller(ANDROID_AUTO), BrowseIds.RECENT, 0, 1, null)
        idle()
        assertEquals(listOf("The Lantern Road"), recent.get().value?.titles())
        val tabsAgain = tree.onGetChildren(session, controller(ANDROID_AUTO), BrowseIds.ROOT, 1, 10, null)
        idle()
        assertEquals(emptyList<MediaItem>(), tabsAgain.get().value)
    }

    @Test fun anEpisodePlaysAloneNotItsPodcastFromIt() {
        val tree = tree(Shelf)
        sessionFor(tree)
        val episode = tree.children("library://podcast/1").single()
        assertEquals("library://podcast_episode/9", episode.mediaId)
        assertEquals(
            MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED,
            episode.mediaMetadata.extras?.getInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS),
        )
    }

    private object Shelf : Catalog by Catalogless {
        override suspend fun recent(limit: Int) = listOf(
            BrowseNode(
                "library://album/7",
                "Blue",
                "Joni Mitchell",
                MediaItemImage(proxyId = "c0ffee"),
                browsable = true,
                mediaType = "album",
            ),
        )

        override suspend fun inProgress(limit: Int) = listOf(
            BrowseNode(
                "library://audiobook/2",
                "The Lantern Road",
                "Ada Quill",
                null,
                false,
                "audiobook",
                played = 0.4,
            ),
        )

        override suspend fun holds(tab: String) = tab == "audiobook"

        override suspend fun children(parentUri: String, offset: Int, limit: Int) = listOf(
            BrowseNode(
                "library://podcast_episode/9",
                "Tides",
                "Harbour Talk",
                null,
                false,
                "podcast_episode",
                1.0,
                true,
            ),
        )
    }

    private companion object {
        const val ANDROID_AUTO = "com.google.android.projection.gearhead"
        const val AUTO_UID = 10_150
    }
}
