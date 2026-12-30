package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.SocketRoute
import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkTest {
    private fun network(vararg own: Pair<String, Int>) =
        LocalNetwork(1, own.mapTo(mutableSetOf()) { (address, prefix) -> OwnAddress(ip(address), prefix) })

    private val wifi = network("192.168.178.55" to 24, "2001:db8:1:2::55" to 64, "fe80::55" to 64)

    @Test fun `a machine beside the phone is on its network`() {
        assertTrue(wifi.carries(route("192.168.178.55", "192.168.178.20")))
        assertTrue(wifi.carries(route("2001:db8:1:2::55", "2001:db8:1:2::20")))
    }

    @Test fun `a machine behind a router is not, private or not`() {
        assertFalse(wifi.carries(route("192.168.178.55", "192.168.179.20")))
        assertFalse(wifi.carries(route("192.168.178.55", "93.184.216.34")))
        assertFalse(wifi.carries(route("2001:db8:1:2::55", "2001:db8:1:3::20")))
    }

    // The address the router's WireGuard gives the phone is of the range at home, which is that of many homes.
    @Test fun `a connection through a VPN is not, though the ranges are the same`() =
        assertFalse(wifi.carries(route("192.168.178.201", "192.168.178.20")))

    @Test fun `the range is as wide as the network says`() {
        val wide = network("10.1.2.3" to 22)
        assertTrue(wide.carries(route("10.1.2.3", "10.1.3.250")))
        assertFalse(wide.carries(route("10.1.2.3", "10.1.4.1")))
        assertFalse(network("10.1.2.3" to 32).carries(route("10.1.2.3", "10.1.2.4")))
    }
}

internal fun ip(address: String): InetAddress = InetAddress.getByName(address)

internal fun route(local: String, remote: String) = SocketRoute(ip(local), ip(remote))
