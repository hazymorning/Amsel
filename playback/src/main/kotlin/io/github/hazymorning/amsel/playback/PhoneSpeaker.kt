package io.github.hazymorning.amsel.playback

import android.content.Context
import android.os.HandlerThread
import androidx.annotation.OptIn
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.WakeLockManager
import androidx.media3.common.util.WifiLockManager
import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.data.DataGraph
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SendspinPlayer
import io.music_assistant.sendspin.api.StopCause
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/** Transport goes through the Music Assistant API, as for any speaker, never to the Sendspin module. */
@OptIn(UnstableApi::class)
class PhoneSpeaker(
    context: Context,
    private val data: DataGraph,
    okHttp: OkHttpClient,
    private val versionName: String,
    appScope: CoroutineScope,
    private val onFailed: (CommandFailure) -> Unit,
) : LocalOutput {
    private val app = context.applicationContext
    private val scope = appScope + Dispatchers.IO
    private val config = MutableStateFlow<LocalPlayerConfig?>(null)
    private val wanted = MutableStateFlow(false)

    private val keptBy = MutableStateFlow(0)
    private val restarting = MutableStateFlow(false)

    private val sendspin = MutableStateFlow<PlayerState>(PlayerState.Disabled)

    private val lockLooper = HandlerThread("Amsel:locks").apply { start() }.looper
    private val wakeLock = WakeLockManager(app, lockLooper, Clock.DEFAULT)
    private val wifiLock = WifiLockManager(app, lockLooper, Clock.DEFAULT)
    private val _playerId = MutableStateFlow<String?>(null)
    private var pausedByInterruption = false
    private val call = CallHold(app, scope, data.session::setInCall)

    val playerId: StateFlow<String?> = _playerId.asStateFlow()

    private val _audible = MutableStateFlow(false)

    val audible: StateFlow<Boolean> = _audible.asStateFlow()

    private val joinWaitsFor = combine(
        data.network.online,
        data.session.client.state,
        data.session.address,
        data.session.checkedHere,
        ::joinWaitsFor,
    ).distinctUntilChanged()
        .onEach { log.i { if (it == null) "May join" else "A join waits for $it" } }
        .stateIn(scope, SharingStarted.Eagerly, "the start")
    private val mayJoin = joinWaitsFor.map { it == null }.stateIn(scope, SharingStarted.Eagerly, false)

    /** The server drops the phone's queue when it leaves, so it stays connected while that queue holds music. */
    private val hasMusic = combine(_playerId, data.speakers.players, data.speakers.gone) { id, players, gone ->
        id !in gone && players[id]?.hasMusic == true
    }

    private val player: SendspinPlayer by lazy {
        val pair: suspend (String) -> Unit = { token -> data.session.api.pairWebPlayer(token) }
        sendspinPlayer(app, okHttp, config, mayJoin, pair, versionName, scope)
    }

    init {
        wakeLock.setEnabled(true)
        wifiLock.setEnabled(true)
        scope.launch {
            data.prefs.prefs.map { it?.phonePlayerId }.distinctUntilChanged().collect { stored ->
                if (stored != null && _playerId.value == null) _playerId.value = stored
            }
        }
        scope.launch {
            val server = combine(wanted, keptBy, hasMusic, data.session.client.state) { want, kept, music, connection ->
                (want || kept > 0 || music) to connection
            }.runningFold(null as ServerInfo?) { last, (want, connection) -> sendspinServer(want, connection, last) }
            combine(server, data.network.metered, restarting) { from, metered, off ->
                from?.takeUnless { off }?.let { configFor(it, metered) }
            }
                // An equal config leaves Sendspin's own connection alone when the control socket reconnects.
                .distinctUntilChanged()
                .collectLatest { next ->
                    // Another codec is a short gap in the music: not for a Wi-Fi that comes and goes.
                    val sameButCodec = next?.copy(codecPreference = config.value?.codecPreference.orEmpty())
                    if (sendspin.value is PlayerState.Connected && sameButCodec == config.value) delay(SETTLE_MS)
                    if (next != config.value) {
                        log.i { if (next == null) "Leaves" else "Joins, ${next.codecPreference.first()} first" }
                    }
                    config.value = next
                }
        }
    }

    fun setWanted(value: Boolean) {
        wanted.value = value
        if (value) startObserving() else call.end()
    }

    /**
     * Moving the music away reads the phone's queue on the server, which drops it the moment the phone's Sendspin
     * client disconnects.
     */
    suspend fun <T> keepConnectedDuring(block: suspend () -> T): T {
        keptBy.update { it + 1 }
        return try {
            block()
        } finally {
            keptBy.update { it - 1 }
        }
    }

    override suspend fun awaitConnected(): String {
        data.session.wake()
        data.session.client.server()
        val refused = refusal(sendspin.value)
        return withTimeoutOrNull(JOIN_WAIT_MS) {
            // The server may have turned the phone away only because the connection was failing.
            if (refused != null) restart()
            val asking = launch { askForPhone() }
            combine(sendspin, data.speakers.players, data.speakers.gone, ::joinedId).filterNotNull().first()
                .also { asking.cancel() }
        } ?: run {
            log.w { "Not ready: $description" }
            throw refused ?: PhoneNotReadyException()
        }
    }

    /** For the log: what a play on this phone waits for. */
    val description: String
        get() {
            val listed = data.speakers.players.value[id]
            val server = when {
                listed == null -> "not listed"
                id in data.speakers.gone.value -> "gone"
                else -> if (listed.available) "available" else "unavailable"
            }
            val waits = joinWaitsFor.value?.let { "a join waits for $it" }
            return listOfNotNull("Sendspin ${nameOf(sendspin.value)}", waits, server).joinToString()
        }

    // The event that lists it can be missing: the server itself says whether it has the phone.
    private suspend fun askForPhone() {
        while (true) {
            delay(ASK_AGAIN_MS)
            val id = (sendspin.value as? PlayerState.Connected)?.playerId ?: continue
            orNullOnFailure { data.speakers.askIfBack(id) }
        }
    }

    private suspend fun restart() {
        restarting.value = true
        try {
            // A client whose audio failed has ended already: it reports nothing until it starts again.
            withTimeoutOrNull(END_WAIT_MS) { sendspin.first { it !is PlayerState.Failed } }
        } finally {
            restarting.value = false
        }
        sendspin.first { it !is PlayerState.Failed }
    }

    override val id: String? get() = _playerId.value

    override fun hold(held: Boolean) {
        if (started) player.hold(held)
    }

    @Volatile private var started = false

    private fun startObserving() {
        if (started) return
        started = true
        scope.launch {
            player.state.collect { state ->
                if (nameOf(state) != nameOf(sendspin.value)) log.i { "Sendspin ${nameOf(state)}" }
                if (state is PlayerState.Connected && _playerId.value != state.playerId) {
                    _playerId.value = state.playerId
                    data.prefs.setPhonePlayerId(state.playerId)
                }
                val awake = awakeFor(state, _audible.value)
                wakeLock.setStayAwake(awake)
                wifiLock.setStayAwake(awake)
                _audible.value = awake
                val was = (sendspin.value as? PlayerState.Connected)?.playerId
                // Each join makes the server rebuild the phone's queue without its time.
                when {
                    was != null && state !is PlayerState.Connected -> data.speakers.left(was)
                    was == null && state is PlayerState.Connected -> data.speakers.rejoined(state.playerId)
                }
                // Its pings notice a dead link first.
                if (was != null && state is PlayerState.Reconnecting) data.session.tryAgain()
                sendspin.value = state
                // Turned off on purpose, the client says goodbye and the server drops the phone at once; after the idle
                // close no event reports that.
                if (state is PlayerState.Disabled && was != null) data.speakers.markGone(was)
            }
        }
        scope.launch {
            player.events.collect { event ->
                val id = _playerId.value ?: return@collect
                when (event) {
                    is PlayerEvent.PlaybackStarted -> {
                        pausedByInterruption = false
                        call.end()
                    }

                    is PlayerEvent.PlaybackStopped -> when (event.cause) {
                        StopCause.FocusLost -> {
                            pausedByInterruption = true
                            call.startIfInCall()
                            localPause(id)
                        }

                        StopCause.Starved, StopCause.SinkFailed -> localPause(id)

                        else -> Unit
                    }

                    PlayerEvent.FocusRegained -> if (pausedByInterruption) {
                        pausedByInterruption = false
                        call.end()
                        player.hold(false)
                        tell(id) { play(it) }
                    }

                    is PlayerEvent.StreamStartedWhileHeld -> tell(event.playerId) { pause(it) }

                    PlayerEvent.ServerRefreshNeeded, is PlayerEvent.Warning -> Unit
                }
            }
        }
    }

    private suspend fun localPause(id: String) {
        player.hold(true)
        tell(id) { pause(it) }
    }

    private suspend fun tell(id: String, command: suspend MaApi.(String) -> Unit) {
        val error = failureOf { data.session.api.command(id) } ?: return
        onFailed(CommandFailure(id, error) { scope.launch { tell(id, command) } })
    }

    private fun configFor(server: ServerInfo, metered: Boolean): LocalPlayerConfig? {
        val (address, token) = data.session.credentials() ?: return null
        return sendspinConfig(address, token, server, deviceName(app), metered)
    }

    private companion object {
        val log = Logger.withTag("Phone")
        const val JOIN_WAIT_MS = 15_000L
        const val ASK_AGAIN_MS = 1_000L
        const val END_WAIT_MS = 500L
        const val SETTLE_MS = 5_000L
    }
}
