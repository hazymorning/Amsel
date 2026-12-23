package io.github.hazymorning.amsel.playback

import android.content.Context
import android.net.ConnectivityManager
import android.os.HandlerThread
import androidx.annotation.OptIn
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.WakeLockManager
import androidx.media3.common.util.WifiLockManager
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.data.DataGraph
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SendspinPlayer
import io.music_assistant.sendspin.api.StopCause
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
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
    debug: Boolean,
    appScope: CoroutineScope,
    private val onFailed: (CommandFailure) -> Unit,
) : LocalOutput {
    private val app = context.applicationContext
    private val scope = appScope + Dispatchers.IO
    private val config = MutableStateFlow<LocalPlayerConfig?>(null)
    private val wanted = MutableStateFlow(false)

    private val keptBy = MutableStateFlow(0)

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

    /** Over TLS the token reaches only the server; over plain http, only on the network checked last. */
    private val retriesSafe = combine(data.session.address, data.session.checkedHere) { address, here ->
        here || address?.baseUrl?.isHttps == true
    }

    /** The server drops the phone's queue when it leaves, so it stays connected while that queue holds music. */
    private val hasMusic = combine(_playerId, data.speakers.players, data.speakers.gone) { id, players, gone ->
        id !in gone && players[id]?.hasMusic == true
    }

    private val player: SendspinPlayer by lazy {
        val pair: suspend (String) -> Unit = { token -> data.session.api.pairWebPlayer(token) }
        sendspinPlayer(app, okHttp, config, pair, versionName, debug, scope)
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
            combine(
                wanted,
                keptBy,
                hasMusic,
                data.session.client.state,
                retriesSafe,
            ) { want, kept, music, connection, safe ->
                Triple(want || kept > 0 || music, connection, safe)
            }.runningFold(null as ServerInfo?) { last, (want, connection, safe) ->
                sendspinServer(want, connection, last, safe)
            }
                // An equal config leaves Sendspin's own connection alone when the control socket reconnects.
                .map { server -> server?.let(::configFor) }
                .distinctUntilChanged()
                .collect { config.value = it }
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
        return withTimeoutOrNull(CONNECT_WAIT_MS) {
            combine(sendspin, data.speakers.players, data.speakers.gone, ::joinedId)
                .filterNotNull()
                .first()
        } ?: throw PhoneNotReadyException()
    }

    /** A Retry after the server turned this phone away has to join it anew first. */
    fun retryAfter(error: Exception, retry: () -> Unit): () -> Unit {
        if ((error as? PhoneNotReadyException)?.stopped != true) return retry
        return {
            scope.launch {
                reconnect()
                retry()
            }
        }
    }

    private suspend fun reconnect() {
        val current = config.value ?: return
        config.value = null
        sendspin.first { it is PlayerState.Disabled }
        config.value = current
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

    private fun configFor(server: ServerInfo): LocalPlayerConfig? {
        val (address, token) = data.session.credentials() ?: return null
        val metered = app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
        return sendspinConfig(address, token, server, deviceName(app), metered)
    }

    private companion object {
        const val CONNECT_WAIT_MS = 15_000L
    }
}
