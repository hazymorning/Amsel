package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.ConnectionState
import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.api.SocketRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeNetworkDetectorTest {
    private val networks = MutableStateFlow(emptyList<LocalNetwork>())
    private val connection = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    private val reading = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    private val serverId = MutableStateFlow<String?>(OURS)
    private val inFront = MutableStateFlow(false)
    private val announced = MutableStateFlow<String?>(null)
    private var searches = 0

    private fun TestScope.detector() = HomeNetworkDetector(
        networks,
        connection,
        reading,
        serverId,
        inFront,
        announcedOn = { announced.filterNotNull().onStart { searches++ } },
        backgroundScope,
    ).also { runCurrent() }

    private fun wifi(handle: Long) = LocalNetwork(handle, setOf(OwnAddress(ip("192.168.178.55"), 24)))

    private fun connected(route: SocketRoute?) = ConnectionState.Connected(ServerInfo(OURS, "2.11.3", 99), null, route)

    private val direct = connected(route("192.168.178.55", "192.168.178.20"))
    private val throughVpn = connected(route("192.168.178.201", "192.168.178.20"))

    @Test fun `on mobile data alone it is away at once, connected or not`() = runTest {
        val detector = detector()
        assertEquals(false, detector.atHome.value)
        connection.value = throughVpn
        assertFalse(detector.check())
        assertEquals(0L, currentTime)
        assertEquals(0, searches)
    }

    @Test fun `a server met on the Wi-Fi is home, without a search`() = runTest {
        networks.value = listOf(wifi(1))
        val detector = detector()
        assertNull(detector.atHome.value)
        connection.value = direct
        runCurrent()
        assertEquals(true, detector.atHome.value)
        assertEquals(0, searches)
    }

    // Every home with the same router has the same range, and the VPN gives the phone an address in it.
    @Test fun `a server reached through a VPN on somebody else's Wi-Fi is not home`() = runTest {
        networks.value = listOf(wifi(1))
        connection.value = throughVpn
        val detector = detector()
        assertNull(detector.atHome.value)
        assertFalse(detector.check())
        runCurrent()
        assertEquals(false, detector.atHome.value)
    }

    @Test fun `at home with the VPN left on the server is heard`() = runTest {
        networks.value = listOf(wifi(1))
        connection.value = throughVpn
        val detector = detector()
        val answer = backgroundScope.async { detector.check() }
        advanceTimeBy(300)
        announced.value = "somebody else's"
        runCurrent()
        assertNull(detector.atHome.value)
        announced.value = OURS
        runCurrent()
        assertTrue(answer.await())
        assertEquals(true, detector.atHome.value)
        assertEquals("one search for both that waited", 1, searches)
    }

    @Test fun `it is home as long as the phone stays on that Wi-Fi, and not on the next`() = runTest {
        networks.value = listOf(wifi(1))
        connection.value = direct
        val detector = detector()
        connection.value = throughVpn
        runCurrent()
        assertEquals(true, detector.atHome.value)
        connection.value = ConnectionState.Idle
        runCurrent()
        assertEquals(true, detector.atHome.value)
        networks.value = emptyList()
        runCurrent()
        assertEquals(false, detector.atHome.value)
        networks.value = listOf(wifi(2))
        runCurrent()
        assertNull(detector.atHome.value)
        advanceTimeBy(6_000)
        assertEquals(false, detector.atHome.value)
    }

    @Test fun `home for one server is not home for another`() = runTest {
        networks.value = listOf(wifi(1))
        connection.value = direct
        val detector = detector()
        connection.value = ConnectionState.Idle
        serverId.value = "the next"
        runCurrent()
        assertNull(detector.atHome.value)
    }

    @Test fun `an announcement missed at first is asked for again`() = runTest {
        networks.value = listOf(wifi(1))
        connection.value = throughVpn
        val detector = detector()
        advanceTimeBy(10_000)
        assertEquals(false, detector.atHome.value)
        val before = searches
        announced.value = OURS
        backgroundScope.launch { inFront.value = true }
        runCurrent()
        assertEquals(before + 1, searches)
        assertEquals(true, detector.atHome.value)
    }

    @Test fun `coming home in the pocket is noticed by what is heard, or by the widget's reading`() = runTest {
        val detector = detector()
        networks.value = listOf(wifi(1))
        announced.value = OURS
        advanceTimeBy(1_100)
        assertEquals(true, detector.atHome.value)

        announced.value = null
        networks.value = listOf(wifi(2))
        advanceTimeBy(6_000)
        assertEquals(false, detector.atHome.value)
        reading.value = direct
        runCurrent()
        assertEquals(true, detector.atHome.value)
    }

    private companion object {
        const val OURS = "ours"
    }
}
