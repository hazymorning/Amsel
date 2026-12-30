package io.github.hazymorning.amsel.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The network on which the signed-in server last passed the `server_id` check, kept until the phone restarts: only
 * there does a home address surely reach the household's machines.
 */
internal class CheckedNetwork(private val network: PhoneNetwork, private val prefs: PrefsStore, scope: CoroutineScope) {
    private val checkedOn = MutableStateFlow<NetworkKey?>(null)
    private val checking = Mutex()

    private val keeping = Mutex()

    val here: StateFlow<Boolean> = combine(network.current, checkedOn, ::matches)
        .stateIn(scope, SharingStarted.Eagerly, false)

    fun isHere(): Boolean = matches(network.current.value, checkedOn.value)

    suspend fun restore() {
        checkedOn.value = prefs.checkedNetwork()?.let(NetworkKey::parse)
    }

    suspend fun passed() {
        network.current.value?.let { keep(it) }
    }

    suspend fun forget() = keep(null)

    suspend fun confirm(answersAsItself: suspend () -> Boolean): Boolean = isHere() || checking.withLock {
        if (isHere()) return@withLock true
        val now = network.current.value ?: return@withLock false
        if (!answersAsItself() || network.current.value != now) return@withLock false
        keep(now)
        true
    }

    /** Under a VPN a connection outlives a change of the network beneath, so no new one checks the server there. */
    suspend fun recheckWhile(connected: Flow<Boolean>, check: suspend () -> Unit) {
        combine(connected, here) { isConnected, isHere -> isConnected && !isHere }
            .distinctUntilChanged()
            .collectLatest { unchecked ->
                while (unchecked) {
                    delay(CHECK_AGAIN_MS)
                    check()
                }
            }
    }

    private suspend fun keep(key: NetworkKey?) = keeping.withLock {
        if (checkedOn.value == key) return@withLock
        checkedOn.value = key
        unlessStorageFull { prefs.saveCheckedNetwork(key?.text) }
    }

    private fun matches(now: NetworkKey?, checked: NetworkKey?) = now != null && now == checked

    private companion object {
        const val CHECK_AGAIN_MS = 2_000L
    }
}
