package io.github.hazymorning.amsel.app

import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Looper
import android.view.KeyEvent
import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.api.FakeMaServer
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.api.fixture
import io.github.hazymorning.amsel.data.AwayFromHomeException
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.TokenCipher
import io.github.hazymorning.amsel.data.downloads.DownloadFile
import io.github.hazymorning.amsel.data.downloads.DownloadManifest
import io.github.hazymorning.amsel.data.downloads.DownloadStore
import io.github.hazymorning.amsel.playback.PlaybackGraph
import io.github.hazymorning.amsel.playback.PlaybackService
import java.io.File
import java.net.InetAddress
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** The whole app against a server that notes what it is told. The kitchen, where a book rests, was chosen at home. */
@RunWith(RobolectricTestRunner::class)
class AwayFromHomeTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val plainVault = object : TokenCipher {
        override fun seal(token: String) = token

        override fun open(sealed: String) = sealed
    }
    private val fake = FakeMaServer(fixture("2.11", "server_info").getValue("response")) { command, _ ->
        val speakers = JsonArray(listOf(speaker(KITCHEN), speaker(PHONE)))
        listOf(FakeMaServer.result(speakers.takeIf { command == "players/all" }))
    }
    private val graph by lazy { AppGraph(app, plainVault) }

    /** What the server was told of the kitchen. */
    private val told: List<String>
        get() = fake.received.filter { "\"$KITCHEN\"" in it.toString() }
            .map { it.getValue("command").jsonPrimitive.content }

    private fun speaker(id: String) = buildJsonObject {
        put("player_id", id)
        put("name", id)
        put("available", true)
        put("playback_state", "paused")
    }

    private fun opened(block: suspend () -> Unit) = runBlocking {
        val socket = fake.server.dispatcher
        fake.server.dispatcher = object : Dispatcher() {
            // This phone's own player finds nobody here.
            override fun dispatch(request: RecordedRequest) =
                if (request.url.encodedPath == "/ws") socket.dispatch(request) else MockResponse(code = 404)
        }
        with(graph.data.prefs) {
            saveServer(fake.address.toString(), fake.serverId, "Home", "token")
            setSpeaker(KITCHEN, KITCHEN)
            setPhonePlayerId(PHONE)
            setSpeakersFromAway(false)
        }
        PlaybackGraph.instance = graph.playbackGraph
        graph.data.start()
        graph.data.session.setForeground(true)
        until { graph.data.session.state.value is SessionState.Ready && graph.data.speakers.loads.value > 0 }
        block()
    }

    private suspend fun until(done: () -> Boolean) = withTimeout(WAIT_MS) {
        while (!done()) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(10)
        }
    }

    @After fun close() {
        runBlocking {
            graph.data.prefs.clearToken()
            graph.data.prefs.setSpeaker(null)
        }
        graph.scope.cancel()
        fake.close()
    }

    private fun networkEvent(event: ConnectivityManager.NetworkCallback.(Network) -> Unit) {
        val network = requireNotNull(connectivity.activeNetwork)
        shadowOf(connectivity).networkCallbacks.forEach { it.event(network) }
    }

    private fun on(vararg transports: Int, own: String?) {
        val network = requireNotNull(connectivity.activeNetwork)
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).run {
            transports.forEach(::addTransportType)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (NetworkCapabilities.TRANSPORT_VPN !in transports) {
                addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            }
        }
        shadowOf(connectivity).setNetworkCapabilities(network, capabilities)
        val address = own?.let {
            ReflectionHelpers.callConstructor(
                LinkAddress::class.java,
                ClassParameter.from(InetAddress::class.java, InetAddress.getByName(it)),
                ClassParameter.from(Int::class.java, 8),
            )
        }
        val link = LinkProperties().apply { setLinkAddresses(listOfNotNull(address)) }
        shadowOf(connectivity).setLinkProperties(network, link)
    }

    @Test fun `on the road nothing Amsel does reaches the speaker chosen at home`() {
        on(NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_VPN, own = null)
        opened {
            val api = graph.data.session.api
            until { graph.playing.speaker.value.isPhone && graph.playing.speakers.value.all { it.isPhone } }
            graph.playback.play(listOf(BOOK))
            graph.playOn.followPlaying()
            assertTrue(failureOf { graph.playbackGraph.commands.play(KITCHEN) } is AwayFromHomeException)
            assertTrue(failureOf { api.transfer(PHONE, KITCHEN, play = true) } is AwayFromHomeException)
            assertEquals(emptyList<String>(), told)
            assertEquals(KITCHEN, graph.data.prefs.current().speakerId)
        }
    }

    @Test fun `the speakers go with the Wi-Fi and come back with it, whatever rests on the phone`() {
        on(NetworkCapabilities.TRANSPORT_WIFI, own = "127.0.0.1")
        val files = listOf(DownloadFile("1", "001.mp3", size = 1, startSec = 0.0, durationSec = 60.0))
        val book = DownloadManifest(BOOK, "1", title = "", mediaType = "audiobook", files = files, complete = true)
        DownloadStore(File(app.noBackupFilesDir, "downloads")).save(book)
        opened {
            until { graph.data.downloads.manifest(BOOK) != null }
            graph.playbackGraph.local.play(BOOK, startMs = 0)
            graph.playbackGraph.local.pause()
            until { graph.playing.speaker.value.id == KITCHEN && graph.playing.speakers.value.size == 2 }
            networkEvent { onLost(it) }
            until { graph.playing.speaker.value.isPhone && graph.playing.speakers.value.all { it.isPhone } }
            networkEvent {
                onCapabilitiesChanged(it, requireNotNull(connectivity.getNetworkCapabilities(it)))
                onLinkPropertiesChanged(it, requireNotNull(connectivity.getLinkProperties(it)))
            }
            until { graph.playing.speaker.value.id == KITCHEN && graph.playing.speakers.value.size == 2 }
            assertEquals(emptyList<String>(), told)
        }
    }

    @Test fun `in the driveway the car's play is for This phone, while Amsel's own reaches the kitchen`() {
        on(NetworkCapabilities.TRANSPORT_WIFI, own = "127.0.0.1")
        opened {
            until { graph.playing.speaker.value.id == KITCHEN }
            graph.playbackGraph.commands.play(KITCHEN)
            assertEquals(listOf("players/cmd/play"), told)

            val key = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY)
            val press = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, key)
            val service = Robolectric.buildService(PlaybackService::class.java, press).create().startCommand(0, 1)
            until { graph.playing.speaker.value.isPhone }
            until { graph.data.prefs.prefs.value?.speakerId == null }
            assertEquals(listOf("players/cmd/play"), told)
            service.destroy()
        }
    }
}

private const val KITCHEN = "kitchen"
private const val PHONE = "phone"
private const val BOOK = "library://audiobook/1"
private const val WAIT_MS = 10_000L
