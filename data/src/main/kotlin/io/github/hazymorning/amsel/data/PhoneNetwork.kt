package io.github.hazymorning.amsel.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import android.provider.Settings
import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.data.downloads.NetworkState
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkKey(val boot: Int, val handles: List<Long>) {
    val text: String get() = "$boot:" + handles.joinToString(",")

    companion object {
        fun parse(text: String): NetworkKey? {
            val boot = text.substringBefore(':').toIntOrNull() ?: return null
            val handles = text.substringAfter(':').split(',').map { it.toLongOrNull() ?: return null }
            return NetworkKey(boot, handles)
        }
    }
}

interface PhoneNetwork {
    val current: StateFlow<NetworkKey?>

    /** False on mobile data without a VPN, where a private address routes into the carrier's network. */
    fun plainHttpAllowed(): Boolean
}

class AndroidPhoneNetwork(context: Context) :
    PhoneNetwork,
    NetworkState {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val boot = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
    } catch (e: Settings.SettingNotFoundException) {
        Random.nextInt(Int.MIN_VALUE, 0)
    }
    private val startedAt = SystemClock.elapsedRealtime()

    private var default = manager.activeNetwork?.let { network ->
        manager.getNetworkCapabilities(network)?.let { network to it }
    }

    // Without VPNs: the networks that carry one are here too.
    private val physical = mutableMapOf<Network, NetworkCapabilities>()

    private val _current = MutableStateFlow<NetworkKey?>(null)
    private val _online = MutableStateFlow(false)
    private val _unmetered = MutableStateFlow(false)
    private val _metered = MutableStateFlow(false)

    override val current: StateFlow<NetworkKey?> = _current.asStateFlow()

    /** Validated or not: a home server answers where Android's internet check fails. */
    override val online: StateFlow<Boolean> = _online.asStateFlow()

    /** Under a VPN, which Android counts as metered itself, the network beneath decides. */
    override val unmetered: StateFlow<Boolean> = _unmetered.asStateFlow()

    /** Whether the app's traffic costs data, as on the last network while there is none. */
    val metered: StateFlow<Boolean> = _metered.asStateFlow()

    /** Since when the phone is on Wi-Fi or a cable, on the elapsed clock; null while it is on neither. */
    @Volatile var wifiSince: Long? = null
        private set

    /** For the log, such as "VPN over mobile data, metered". */
    @Volatile var description: String = ""
        private set

    init {
        publish()
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
                    update { default = network to capabilities }

                override fun onLost(network: Network) = update { default = null }
            },
        )
        manager.registerNetworkCallback(
            NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
                    update { physical[network] = capabilities }

                override fun onLost(network: Network) = update { physical -= network }
            },
        )
    }

    override fun plainHttpAllowed(): Boolean {
        val capabilities = manager.activeNetwork?.let(manager::getNetworkCapabilities) ?: return true
        return !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    @Synchronized
    private fun update(change: () -> Unit) {
        change()
        publish()
    }

    private fun publish() {
        val underVpn = default?.second?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val carriers = if (underVpn) physical.values.toList() else listOfNotNull(default?.second)
        if (carriers.isNotEmpty()) {
            _metered.value = carriers.none { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
        }
        _unmetered.value = physical.values.any { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
        _current.value = default?.let { (network, _) ->
            val beneath = if (underVpn) physical.keys.map { it.networkHandle }.sorted() else emptyList()
            NetworkKey(boot, listOf(network.networkHandle) + beneath)
        }
        _online.value = default?.second?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val onWifi = physical.values.any {
            it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
        wifiSince = if (onWifi) wifiSince ?: arrivedAt() else null
        val before = description
        description = describe(underVpn, carriers)
        if (description != before) log.i { description }
    }

    private fun describe(underVpn: Boolean, carriers: List<NetworkCapabilities>): String {
        val capabilities = default?.second ?: return "No network"
        val kinds = carriers.map { it.kind() }.distinct().joinToString(" and ")
        val checked = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return listOfNotNull(
            if (underVpn) "VPN over ${kinds.ifEmpty { "nothing" }}" else kinds,
            if (_metered.value) "metered" else "unmetered",
            "without internet".takeUnless { checked },
        ).joinToString()
    }

    private fun NetworkCapabilities.kind(): String = when {
        hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
        else -> "another network"
    }

    // A network the phone was on before the app started is not one it has just come to.
    private fun arrivedAt(): Long {
        val now = SystemClock.elapsedRealtime()
        return if (now - startedAt < ALREADY_THERE_MS) Long.MIN_VALUE / 2 else now
    }

    private companion object {
        val log = Logger.withTag("Network")
        const val ALREADY_THERE_MS = 1_000L
    }
}
