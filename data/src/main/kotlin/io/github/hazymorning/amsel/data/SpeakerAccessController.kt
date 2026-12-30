package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.SpeakerAccess
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The speakers in the home obey only at home, unless the user allows them from anywhere. */
class AwayFromHomeException : MaException("Away from home only This phone plays")

/**
 * Away from home nobody hears what a speaker there does, or whom it wakes: only This phone obeys, and on its own. The
 * user can allow the speakers from anywhere.
 */
class SpeakerAccessController(
    private val prefs: PrefsStore,
    private val network: HomeNetworkDetector,
    private val groups: GroupMembership,
    inFront: Flow<Boolean>,
    scope: CoroutineScope,
) : SpeakerAccess {
    private val _away = MutableStateFlow<Boolean?>(null)

    /** Whether the app offers This phone alone; null until the settings are read. */
    val away: StateFlow<Boolean?> = _away.asStateFlow()

    init {
        scope.launch {
            var wasHome = false
            combine(prefs.prefs.filterNotNull().map { it.speakersFromAway }, network.atHome) { allowed, atHome ->
                if (allowed) false else atHome?.not()
            }.distinctUntilChanged().collectLatest { away ->
                // In the background a speaker's media card outlasts a short Wi-Fi gap: it could not come back there.
                if (away == true && wasHome) withTimeoutOrNull(SHORT_GAP_MS) { inFront.first { it } }
                if (away == null) _away.compareAndSet(null, false) else _away.value = away
                wasHome = network.atHome.value == true
            }
        }
    }

    override suspend fun check(speakers: Set<String>) {
        if (currentCoroutineContext()[Exempt] != null) return
        val prefs = prefs.current()
        if (prefs.speakersFromAway || network.isAtHome) return
        if (prefs.phonePlayerId != null && speakers == setOf(prefs.phonePlayerId)) return onItsOwn(prefs.phonePlayerId)
        if (network.check()) return
        _away.value = true
        throw AwayFromHomeException()
    }

    /** In a group the speakers at home would do too what the phone is asked for. */
    private suspend fun onItsOwn(phoneId: String) {
        if (groups.has(phoneId) && !network.check()) withContext(Exempt()) { groups.leave(phoneId) }
    }

    /** Whether the speakers may be offered now; where that is open, the server is looked for first. */
    suspend fun allowsSpeakers(): Boolean = prefs.current().speakersFromAway || network.check()

    /** For what the user asked for at home and is due only now, as the end of the sleep timer. */
    suspend fun <T> askedAtHome(command: suspend () -> T): T = withContext(Exempt()) { command() }

    private class Exempt : AbstractCoroutineContextElement(Exempt) {
        companion object : CoroutineContext.Key<Exempt>
    }

    private companion object {
        const val SHORT_GAP_MS = 20_000L
    }
}
