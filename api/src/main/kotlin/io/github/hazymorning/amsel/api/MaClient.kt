package io.github.hazymorning.amsel.api

import co.touchlab.kermit.Logger
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

public sealed interface ConnectionState {
    /** Stopped or never started: not signed in, or no connection wanted now. */
    public data object Idle : ConnectionState

    public data object Connecting : ConnectionState

    /** [route] is null where it cannot be told, as through a proxy. */
    public data class Connected(val server: ServerInfo, val user: MaUser?, val route: SocketRoute? = null) :
        ConnectionState

    /** Unreachable; it stays so through the retries until one connects. */
    public data object Offline : ConnectionState

    /** The token was refused, or the server was set up anew (another `server_id` where it answered before). */
    public data object SignedOut : ConnectionState

    /** The server's schema is too old. Reconnecting stops. */
    public data object Unsupported : ConnectionState
}

public class MaClient(
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    private val speakerAccess: SpeakerAccess,
    private val patience: Duration = 3.seconds,
    /**
     * True on the network where the server last answered with its own id: another id there means it was set up anew.
     */
    private val sameNetwork: () -> Boolean = { false },
) {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    private val _events =
        MutableSharedFlow<MaEvent>(extraBufferCapacity = 512, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val lock = Any()
    private var connect: (suspend () -> Unit)? = null
    private var loop: Job? = null
    private var socket: MaSocket? = null
    private val retryNow = Channel<Unit>(Channel.CONFLATED)

    public val state: StateFlow<ConnectionState> = _state.asStateFlow()
    public val events: SharedFlow<MaEvent> = _events.asSharedFlow()

    /** Counts the connections. */
    @Volatile internal var connection: Int = 0
        private set

    /** Replaces any connection. The token goes only to the server whose first frame names [serverId]. */
    public fun start(address: ServerAddress, token: String, serverId: String): Unit = synchronized(lock) {
        connect = { runLoop(address, token, serverId) }
        restart()
    }

    public fun stop(): Unit = synchronized(lock) {
        end()
        connect = null
        _state.value = ConnectionState.Idle
    }

    /**
     * A waiting retry goes now, and a connection that died unnoticed is replaced; unless [always], only one that has
     * been quiet is asked.
     */
    public fun check(always: Boolean = true) {
        val s = synchronized(lock) { socket }
        if (s == null) retryNow.trySend(Unit) else scope.launch { answers(s, always) }
    }

    /** Waits for a connection that answers, up to 10 s for a new one. */
    public suspend fun server(): ServerInfo {
        answering() ?: answering()
        return connected().server
    }

    internal suspend fun call(
        command: String,
        args: JsonObject? = null,
        timeout: Duration = MaSocket.CALL_TIMEOUT,
    ): JsonElement? = callOnConnection(command, args, timeout).first

    internal suspend inline fun call(
        command: String,
        timeout: Duration = MaSocket.CALL_TIMEOUT,
        build: JsonObjectBuilder.() -> Unit,
    ): JsonElement? = call(command, buildJsonObject(build), timeout)

    internal suspend fun callOnConnection(
        command: String,
        args: JsonObject? = null,
        timeout: Duration = MaSocket.CALL_TIMEOUT,
    ): Pair<JsonElement?, Deferred<Unit>> {
        // Checked before it is sent: a command lost with a dead connection may still arrive, and a repeat runs twice.
        val s = answering() ?: answering() ?: throw MaConnectionException("Not connected")
        speakersOf(command, args)?.let { ask(it, command) }
        return s.call(command, args, timeout) to s.closed
    }

    private suspend fun ask(speakers: Set<String>, command: String) = try {
        speakerAccess.check(speakers)
    } catch (e: MaException) {
        log.w { "$command not sent: ${e.message}" }
        throw e
    }

    private suspend fun answering(): MaSocket? {
        connected()
        return synchronized(lock) { socket }?.takeIf { answers(it) }
    }

    private suspend fun answers(s: MaSocket, always: Boolean = false): Boolean {
        if (s.answers(always)) return true
        synchronized(lock) { if (socket === s) restart() }
        return false
    }

    private suspend fun connected(): ConnectionState.Connected {
        if (state.value !is ConnectionState.Connected) retryNow.trySend(Unit)
        return withTimeoutOrNull(CONNECT_WAIT) {
            state.first {
                it is ConnectionState.Connected || it == ConnectionState.SignedOut || it == ConnectionState.Unsupported
            }
        } as? ConnectionState.Connected ?: throw MaConnectionException("Not connected")
    }

    private fun restart() {
        end()
        _state.value = ConnectionState.Connecting
        loop = scope.launch { connect?.invoke() }
    }

    private fun end() {
        loop?.cancel()
        loop = null
        socket?.close()
        socket = null
    }

    private suspend fun runLoop(address: ServerAddress, token: String, serverId: String) {
        var failures = 0
        var strangers = 0
        while (true) {
            // Events pass only once the socket has named this server; anything earlier is untrusted.
            val ours = AtomicBoolean(false)
            val s = MaSocket(http, address, patience) { if (ours.get()) _events.tryEmit(it) }
            try {
                val info = s.open()
                if (info.serverId == serverId) {
                    ours.set(true)
                    strangers = 0
                    if (!Schema.isSupported(info.schemaVersion)) return publish(ConnectionState.Unsupported)
                    val user = authenticate(s, token)
                    log.i { "Connected to Music Assistant ${info.serverVersion}, schema ${info.schemaVersion}" }
                    failures = 0
                    publish(ConnectionState.Connected(info, user, s.route), s)
                    s.closed.await()
                    publish(ConnectionState.Connecting)
                    continue
                }
                log.w { "Another server answers" }
                // Another id gets no token. Two in a row where the server answered before mean it was set up anew.
                if (++strangers >= SET_UP_ANEW_AFTER && sameNetwork()) return publish(ConnectionState.SignedOut)
            } catch (e: MaCommandException) {
                // A server set up anew has no users: like a refused token, no retry can sign in.
                if (e.isAuthError || e.isSetupRequired) return publish(ConnectionState.SignedOut)
                strangers = 0
            } catch (e: MaConnectionException) {
                strangers = 0
            } finally {
                s.close()
            }
            failures++
            publish(ConnectionState.Offline)
            withTimeoutOrNull(backoffSeconds(failures).seconds) { retryNow.receive() }
        }
    }

    private suspend fun publish(next: ConnectionState, connected: MaSocket? = null) {
        val self = currentCoroutineContext().job
        synchronized(lock) {
            if (loop !== self) throw CancellationException("Replaced by a newer start or stop")
            socket = connected
            if (connected != null) connection++
            _state.value = next
        }
    }

    private companion object {
        val log = Logger.withTag("Connection")
        val CONNECT_WAIT = 10.seconds
        const val SET_UP_ANEW_AFTER = 2

        fun backoffSeconds(failures: Int): Long = if (failures > 5) 30 else 1L shl (failures - 1)
    }
}

/** A user object that does not decode gives null, never a failed connection. */
internal suspend fun authenticate(socket: MaSocket, token: String): MaUser? {
    val result = socket.call("auth", buildJsonObject { put("token", token) }) as? JsonObject
    return result?.get("user")?.let { decodeLeniently(MaUser.serializer(), it) }
}
