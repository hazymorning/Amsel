package io.github.hazymorning.amsel.journey

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.amsel.AmselApp
import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.MainActivity
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.albumTracks
import io.github.hazymorning.amsel.api.endlessMixOf
import io.github.hazymorning.amsel.api.fakeSpeakers
import io.github.hazymorning.amsel.api.libraryItems
import io.github.hazymorning.amsel.api.liveServer
import io.github.hazymorning.amsel.data.TokenCipher
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.PlaybackService
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities

class JourneyApp : AmselApp() {
    override fun onCreate() {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val wifi = ShadowNetworkCapabilities.newInstance()
        shadowOf(wifi).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        shadowOf(connectivity).setNetworkCapabilities(requireNotNull(connectivity.activeNetwork), wifi)
        super.onCreate()
        graph.data.session.setForeground(true)
    }

    override fun createGraph(): AppGraph = AppGraph(
        this,
        object : TokenCipher {
            override fun seal(token: String) = token

            override fun open(sealed: String) = sealed
        },
    )
}

/** One walk through the app, step by step, on the library and the fake speakers live.sh sets up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [36], application = JourneyApp::class, qualifiers = "w411dp-h891dp-xxhdpi")
class LiveJourneyTest {
    val compose = createAndroidComposeRule<MainActivity>()

    private val playbackService = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val intent = Intent(MediaSessionService.SERVICE_INTERFACE)
            val service = Robolectric.buildService(PlaybackService::class.java, intent).create().get()
            val name = ComponentName(app, PlaybackService::class.java)
            shadowOf(app).setComponentNameAndServiceForBindService(name, service.onBind(intent))
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(playbackService).around(compose)

    private val graph by lazy { compose.activity.graph }
    private val api get() = graph.data.session.api
    private lateinit var kitchen: String
    private lateinit var living: String

    @Test fun `set up, sign in, play an album on Kitchen, move within it and take it along`() {
        assumeTrue("MA_URL not set", liveServer != null)
        findTheServer()
        signIn()
        val speakers = runBlocking { api.fakeSpeakers() }
        kitchen = speakers.getValue("Kitchen")
        living = speakers.getValue("Living Room")
        runBlocking {
            graph.data.prefs.setSpeakersFromAway(true)
            graph.data.prefs.setSpeaker(kitchen)
        }
        playAnAlbum()
        seekWhileItPlays()
        seekWhilePaused()
        takeItAlong()
        startAnEndlessMix()
        openSimilarSongs()
        runBlocking { api.clearQueue(living) }
    }

    private fun findTheServer() {
        waitFor("Find my server")
        compose.onNodeWithText("Find my server").performClick()
        compose.waitUntil(15_000) { shows(hasText("Type an address")) || shows(hasSetTextAction()) }
        if (!shows(hasSetTextAction())) compose.onNodeWithText("Type an address").performClick()
        compose.waitUntil(5_000) { shows(hasSetTextAction()) }
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("$liveServer".removePrefix("http://"))
        compose.onNodeWithText("Connect").performClick()
    }

    private fun signIn() {
        waitFor("Username")
        compose.onNode(hasSetTextAction() and hasText("Username")).performTextInput("amsel")
        compose.onNode(hasSetTextAction() and hasText("Password")).performTextInput("amsel-test-pw")
        compose.onNode(hasText("Sign in") and !hasSetTextAction() and hasClickAction()).performClick()

        waitFor("Long-press a heading", 30_000)
        compose.onNodeWithContentDescription("Dismiss tip").performClick()
        compose.waitUntil(5_000) { !shows(hasContentDescription("Dismiss tip")) }
        waitFor("New in your library", 30_000)
        compose.onNodeWithContentDescription("Dismiss tip").assertDoesNotExist()
    }

    private fun playAnAlbum() {
        compose.onNodeWithContentDescription("Library").performClick()
        waitFor("Albums")
        compose.onNodeWithText("Albums").performClick()
        waitFor("First Light", 30_000)
        compose.onAllNodesWithText("First Light").onFirst().performClick()
        waitFor("Shuffle")
        val plays = compose.onAllNodes(hasContentDescription("Play") and hasClickAction())
        val page = plays.fetchSemanticsNodes().withIndex().minBy { it.value.boundsInRoot.top }.index
        plays[page].performClick()

        compose.waitUntil(30_000) { shows(hasContentDescription("Pause")) }
        waitFor("Kitchen")
        compose.waitUntil(30_000) { onKitchen().state == "playing" }
    }

    /**
     * A seek shows its target at once, never the server's old time added to it. See docs/API-NOTES.md, "Position after
     * a seek or a play".
     */
    private fun seekWhileItPlays() {
        val shown = CopyOnWriteArrayList<NowPlayingUi>()
        val watching = graph.scope.launch { graph.playing.nowPlaying.collect { it?.let(shown::add) } }
        val song = onKitchen().currentItem?.queueItemId
        val sought = System.nanoTime()
        control(PlayerControl.Seek(4_000))
        await { shown.any { it.arriving && it.positionMs == 4_000L } }
        await(20_000) { graph.playing.nowPlaying.value?.arriving == false }
        watching.cancel()
        val passedMs = (System.nanoTime() - sought) / 1_000_000
        // The songs are seconds long, so a slow server may be in the next one by now; only the sought one counts.
        val from = shown.indexOfFirst { it.arriving && it.positionMs == 4_000L }
        val after = shown.drop(from).takeWhile { it.key == shown[from].key }.map { it.positionMs }
        assertTrue("shown after the seek: $after", after.all { it in 4_000..4_500 + passedMs })
        val now = onKitchen()
        assertTrue(
            "the server at ${now.elapsedTime}",
            now.currentItem?.queueItemId != song || now.elapsedTime in 3.5..(6.5 + passedMs / 1000.0),
        )
    }

    /** It is not sent; the next play starts there. See docs/API-NOTES.md, "A seek starts playback". */
    private fun seekWhilePaused() {
        await(20_000) { onKitchen().let { it.state == "playing" && it.elapsedTime >= 2.0 } }
        control(PlayerControl.PlayPause)
        await(20_000) { onKitchen().state != "playing" }
        val rested = onKitchen().elapsedTime
        control(PlayerControl.Seek(1_000))
        await { graph.playing.nowPlaying.value?.let { it.positionMs == 1_000L && !it.isPlaying } == true }
        Thread.sleep(1_500)
        compose.waitForIdle()
        val resting = onKitchen()
        assertTrue(
            "the paused speaker was sent a seek: $resting",
            resting.state != "playing" && resting.elapsedTime == rested,
        )
        control(PlayerControl.PlayPause)
        await(20_000) { onKitchen().let { it.state == "playing" && it.elapsedTime in 0.5..(rested - 0.5) } }
    }

    /** Choosing another speaker while music plays offers Take it along; the transfer empties the old queue. */
    private fun takeItAlong() {
        compose.onNodeWithContentDescription("Speaker: Kitchen, playing. Choose speaker").performClick()
        waitFor("Play on")
        compose.onNodeWithText("Living Room").performClick()
        waitFor("Take it along")
        compose.onNodeWithText("Take it along").performClick()
        await(30_000) {
            val there = queue(living)
            there.state == "playing" && there.currentItem != null && onKitchen().items == 0
        }
        await { graph.playing.speaker.value.id == living }
        waitFor("Speaker: Living Room, playing. Choose speaker")
    }

    private fun startAnEndlessMix() {
        await { graph.data.extras.offered.value.mix }
        compose.onNodeWithContentDescription("More options for First Light").performClick()
        waitFor("Endless mix")
        compose.onNodeWithText("Endless mix").performClick()
        await(30_000) {
            queue(living).let { it.isDynamic && it.endlessMixOf == "First Light" && it.state == "playing" }
        }
        await(20_000) { graph.playing.nowPlaying.value?.mix == "First Light" }

        // During the mix the album's menu leaves out what the server would only add as another source of it.
        // See docs/API-NOTES.md, "Play next and Add to Up next in a mix".
        compose.onNodeWithContentDescription("More options for First Light").performClick()
        waitFor("Endless mix")
        compose.onNodeWithText("Add to Up next").assertDoesNotExist()
        compose.onNodeWithText("Play next").assertDoesNotExist()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).onFirst()
            .performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitUntil(10_000) { !shows(hasText("Endless mix")) }
    }

    private fun openSimilarSongs() {
        val firstSong = runBlocking {
            val album = api.libraryItems(MediaType.Album).first { it.name == "First Light" }
            api.albumTracks(album.itemId, album.provider).first().name
        }
        val held = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        compose.onAllNodes(hasText(firstSong) and held).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        waitFor("Similar songs")
        compose.onNodeWithText("Play next").assertExists()
        compose.onNodeWithText("Similar songs").performClick()
        compose.waitUntil(20_000) { shows(hasText("Similar to", substring = true)) }
    }

    private fun shows(what: SemanticsMatcher) = compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String, timeoutMs: Long = 20_000) = compose.waitUntil(timeoutMs) {
        shows(hasText(text, substring = true) or hasContentDescription(text, substring = true))
    }

    private fun await(timeoutMs: Long = 10_000, done: () -> Boolean) = compose.waitUntil(timeoutMs) {
        compose.waitForIdle()
        done()
    }

    private fun control(press: PlayerControl) = compose.runOnUiThread { graph.playback.control(press) }

    private fun queue(id: String) = runBlocking { api.queues().first { it.queueId == id } }

    private fun onKitchen() = queue(kitchen)
}
