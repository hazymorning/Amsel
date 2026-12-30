package io.github.hazymorning.amsel.data

import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
class PhoneNetworkTest {
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(ConnectivityManager::class.java)

    private fun on(vararg transports: Int) {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        transports.forEach { shadowOf(capabilities).addTransportType(it) }
        shadowOf(manager).setNetworkCapabilities(requireNotNull(manager.activeNetwork), capabilities)
    }

    @Test fun `plain http stays on the phone on mobile data, unless a VPN carries it`() {
        val network = AndroidPhoneNetwork(app)
        on(NetworkCapabilities.TRANSPORT_CELLULAR)
        assertFalse(network.plainHttpAllowed())
        on(NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_VPN)
        assertTrue(network.plainHttpAllowed())
        on(NetworkCapabilities.TRANSPORT_WIFI)
        assertTrue(network.plainHttpAllowed())
    }

    private fun hears(id: Int, vararg transports: Int, unmetered: Boolean) {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        transports.forEach { shadowOf(capabilities).addTransportType(it) }
        if (unmetered) shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val network = ShadowNetwork.newInstance(id)
        shadowOf(manager).networkCallbacks.forEach { it.onCapabilitiesChanged(network, capabilities) }
    }

    private fun has(id: Int, vararg own: Pair<String, Int>) {
        val link = link(*own)
        shadowOf(manager).networkCallbacks.forEach { it.onLinkPropertiesChanged(ShadowNetwork.newInstance(id), link) }
    }

    private fun link(vararg own: Pair<String, Int>) = LinkProperties().apply {
        setLinkAddresses(
            own.map { (address, prefix) ->
                ReflectionHelpers.callConstructor(
                    LinkAddress::class.java,
                    ClassParameter.from(InetAddress::class.java, ip(address)),
                    ClassParameter.from(Int::class.java, prefix),
                )
            },
        )
    }

    private fun loses(id: Int) = shadowOf(manager).networkCallbacks.forEach {
        it.onLost(ShadowNetwork.newInstance(id))
    }

    @Test fun `whether data costs is up to the network beneath a VPN, and stays while there is none`() {
        val network = AndroidPhoneNetwork(app)
        hears(WIFI, NetworkCapabilities.TRANSPORT_WIFI, unmetered = true)
        hears(VPN, NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_VPN, unmetered = false)
        assertFalse(network.metered.value)
        loses(WIFI)
        hears(MOBILE, NetworkCapabilities.TRANSPORT_CELLULAR, unmetered = false)
        hears(VPN, NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_VPN, unmetered = false)
        assertTrue(network.metered.value)
        assertEquals("VPN over mobile data, metered, without internet", network.description)
        loses(MOBILE)
        loses(VPN)
        assertTrue(network.metered.value)
        hears(WIFI, NetworkCapabilities.TRANSPORT_WIFI, unmetered = true)
        assertFalse(network.metered.value)
    }

    @Test fun `the Wi-Fi beneath a VPN keeps its own addresses, without the VPN's`() {
        val network = AndroidPhoneNetwork(app)
        hears(WIFI, NetworkCapabilities.TRANSPORT_WIFI, unmetered = true)
        has(WIFI, "192.168.178.55" to 24)
        assertEquals(setOf(OwnAddress(ip("192.168.178.55"), 24)), network.locals.value.single().own)
        hears(VPN, NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_VPN, unmetered = false)
        has(VPN, "192.168.178.201" to 24)
        assertEquals(setOf(OwnAddress(ip("192.168.178.55"), 24)), network.locals.value.single().own)
        has(VPN, "192.168.178.55" to 24)
        assertEquals(emptySet<OwnAddress>(), network.locals.value.single().own)
    }

    @Test fun `mobile data is no local network, with a VPN or without`() {
        val network = AndroidPhoneNetwork(app)
        hears(MOBILE, NetworkCapabilities.TRANSPORT_CELLULAR, unmetered = false)
        has(MOBILE, "10.20.30.40" to 30)
        hears(VPN, NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_VPN, unmetered = false)
        has(VPN, "192.168.178.201" to 24)
        assertEquals(emptyList<LocalNetwork>(), network.locals.value)
    }

    @Test fun `the Wi-Fi is known from the start`() {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).run {
            addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        val wifi = requireNotNull(manager.activeNetwork)
        shadowOf(manager).setNetworkCapabilities(wifi, capabilities)
        shadowOf(manager).setLinkProperties(wifi, link("192.168.178.55" to 24))
        val local = LocalNetwork(wifi.networkHandle, setOf(OwnAddress(ip("192.168.178.55"), 24)))
        assertEquals(listOf(local), AndroidPhoneNetwork(app).locals.value)
    }

    @Test fun `a network is kept as text and read back`() {
        val key = NetworkKey(boot = 12, handles = listOf(4294967309L, 8589934605L))
        assertEquals(key, NetworkKey.parse(key.text))
        assertNull(NetworkKey.parse("12:wifi"))
        assertNull(NetworkKey.parse(""))
    }

    private companion object {
        const val WIFI = 201
        const val MOBILE = 202
        const val VPN = 203
    }
}
