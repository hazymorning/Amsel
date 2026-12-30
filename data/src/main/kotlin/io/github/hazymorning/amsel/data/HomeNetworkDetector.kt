package io.github.hazymorning.amsel.data

import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.api.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The phone is at home on a Wi-Fi or a cable on which it met the server, for as long as it stays there. The addresses
 * of a connection tell that; where a VPN hides them, the server's own announcement on that network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeNetworkDetector(
    private val networks: StateFlow<List<LocalNetwork>>,
    private val connection: StateFlow<ConnectionState>,
    /** The widget's own connection while the app's is closed. */
    private val reading: StateFlow<ConnectionState>,
    private val serverId: StateFlow<String?>,
    inFront: Flow<Boolean>,
    announcedOn: (LocalNetwork) -> Flow<String>,
    scope: CoroutineScope,
) {
    private data class Meeting(val network: Long, val serverId: String?)

    private val met = MutableStateFlow<Set<Meeting>>(emptySet())
    private val missed = MutableStateFlow<Set<Meeting>>(emptySet())

    // One search for all who wait for it.
    private val heard: SharedFlow<Unit> = combine(networks.distinctUntilChangedBy(::handles), serverId) { here, id ->
        here.map { network -> announcedOn(network).filter { it == id }.map { meet(network, id, "announcement") } }
    }.flatMapLatest { it.merge() }.shareIn(scope, SharingStarted.WhileSubscribed())

    /** Null while it is open: on a network where the server was neither met nor looked for long enough. */
    val atHome: StateFlow<Boolean?> = combine(networks, serverId, met, missed) { _, _, _, _ -> now() }
        .stateIn(scope, SharingStarted.Eagerly, now())

    init {
        scope.launch { combine(networks, connection, reading, ::Triple).collect { noteConnections() } }
        scope.launch {
            combine(networks.map(::handles), serverId, connection.map(::use), inFront, ::Occasion)
                .distinctUntilChanged()
                .collectLatest { occasion ->
                    // At home a connection tells it by itself, and sooner.
                    if (occasion.use != Use.Connected) delay(CONNECT_MS)
                    check()
                }
        }
        scope.launch { atHome.collect { if (it == false) log.i { "Not at home" } } }
    }

    /** Whether it is known now, without looking for the server. */
    val isAtHome: Boolean get() = now() == true

    /** Where it is open, or the server was missed, it is looked for first, for [SEARCH_MS] at most. */
    suspend fun check(): Boolean {
        noteConnections()
        if (!isAtHome && networks.value.isNotEmpty()) search()
        return isAtHome
    }

    private suspend fun search() {
        val here = here()
        withTimeoutOrNull(SEARCH_MS) { merge(heard, atHome.filter { it == true }).first() }
            ?: missed.update { it + here }
    }

    // On no such network it is false at once.
    private fun now(): Boolean? = when {
        here().any(met.value::contains) -> true
        missed.value.containsAll(here()) -> false
        else -> null
    }

    private fun here(): List<Meeting> = handles(networks.value).map { Meeting(it, serverId.value) }

    private fun noteConnections() {
        for (state in listOf(connection.value, reading.value)) {
            val connected = state as? ConnectionState.Connected ?: continue
            val route = connected.route ?: continue
            networks.value.filter { it.carries(route) }.forEach { meet(it, connected.server.serverId, "address") }
        }
    }

    private fun meet(network: LocalNetwork, serverId: String?, by: String) {
        val meeting = Meeting(network.handle, serverId)
        if (meeting !in met.value) log.i { "At home, by the server's $by" }
        met.update { it + meeting }
    }

    private enum class Use { None, Connecting, Connected }

    private data class Occasion(val networks: List<Long>, val serverId: String?, val use: Use, val inFront: Boolean)

    private fun use(state: ConnectionState) = when (state) {
        ConnectionState.Idle, ConnectionState.SignedOut, ConnectionState.Unsupported -> Use.None
        ConnectionState.Connecting, ConnectionState.Offline -> Use.Connecting
        is ConnectionState.Connected -> Use.Connected
    }

    private fun handles(networks: List<LocalNetwork>): List<Long> = networks.map { it.handle }

    private companion object {
        val log = Logger.withTag("Network")

        const val CONNECT_MS = 1_000L

        // Time for an announcement asked for three times, as one gets lost on Wi-Fi now and then.
        const val SEARCH_MS = 4_000L
    }
}
