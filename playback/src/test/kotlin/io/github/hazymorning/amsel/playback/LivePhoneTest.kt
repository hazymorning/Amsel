package io.github.hazymorning.amsel.playback

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.api.MaAuth
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.QueueOption
import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.api.libraryItems
import io.github.hazymorning.amsel.api.liveServer
import io.github.hazymorning.amsel.api.queue
import io.github.hazymorning.amsel.api.waitFor
import io.github.hazymorning.amsel.data.AndroidPhoneNetwork
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.TokenCipher
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class LivePhoneTest {
    /** The releases announce the return by different events: docs/API-NOTES.md, "This phone (Sendspin)". */
    @Test fun `this phone leaves the server with a song in its queue and comes back ready to play`() {
        assumeTrue("MA_URL not set", liveServer != null)
        withPhone(checkNotNull(liveServer)) { data, phone, failures ->
            val api = data.session.api
            phone.setWanted(true)
            val id = phone.awaitConnected()
            val song = api.libraryItems(MediaType.Track, LibrarySort.AToZ).first().uri
            // Added to an empty queue, it does not play.
            api.playMedia(id, listOf(song), QueueOption.Add)
            waitFor { api.queue(id)?.takeIf { it.items > 0 } }
            // A phone that still pairs, after its first join, leaves without a goodbye.
            delay(3.seconds)
            phone.setWanted(false)
            waitFor { api.players().takeIf { all -> all.none { it.playerId == id && it.available } } }
            phone.setWanted(true)
            assertEquals(id, phone.awaitConnected())
            assertTrue(failures.toString(), failures.isEmpty())
        }
    }

    /** Robolectric's AudioTrack takes no audio, so the client ends as on a phone whose audio fails. */
    @Test fun `this phone joins again for the next play after its audio failed`() {
        assumeTrue("MA_URL not set", liveServer != null)
        withPhone(checkNotNull(liveServer)) { data, phone, _ ->
            val api = data.session.api
            phone.setWanted(true)
            val id = phone.awaitConnected()
            api.playMedia(id, listOf(api.libraryItems(MediaType.Album).first().uri), QueueOption.Replace)
            waitFor { phone.description.takeIf { "SetupFailed" in it } }
            assertEquals(id, phone.awaitConnected())
        }
    }
}

internal fun withPhone(
    address: ServerAddress,
    block: suspend (DataGraph, PhoneSpeaker, List<CommandFailure>) -> Unit,
) = runBlocking {
    val app = RuntimeEnvironment.getApplication()
    onWifi(app)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    scope.launch { runClock() }
    val http = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    val plain = object : TokenCipher {
        override fun seal(token: String) = token

        override fun open(sealed: String) = sealed
    }
    val data = DataGraph(app, http, scope, plain, AndroidPhoneNetwork(app), startDownloads = {})
    val failures = CopyOnWriteArrayList<CommandFailure>()
    val phone = PhoneSpeaker(app, data, http, "test", scope, failures::add)
    try {
        data.start()
        data.session.signIn(address, MaAuth(http).probe(address).info, "amsel", "amsel-test-pw")
        data.session.setForeground(true)
        block(data, phone, failures)
    } finally {
        phone.setWanted(false)
        data.session.client.stop()
        scope.cancel()
    }
}

// The phone reports for play once its clock follows the server's; Robolectric's stands still.
private suspend fun runClock() {
    var last = System.nanoTime()
    while (true) {
        delay(1)
        val ms = (System.nanoTime() - last) / 1_000_000
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
        last += ms * 1_000_000
    }
}

private fun onWifi(app: Application) {
    val connectivity = app.getSystemService(ConnectivityManager::class.java)
    val wifi = ShadowNetworkCapabilities.newInstance()
    shadowOf(wifi).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
    shadowOf(wifi).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    shadowOf(wifi).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    shadowOf(connectivity).setNetworkCapabilities(requireNotNull(connectivity.activeNetwork), wifi)
}
