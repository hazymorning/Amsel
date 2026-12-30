package io.github.hazymorning.amsel.data

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
