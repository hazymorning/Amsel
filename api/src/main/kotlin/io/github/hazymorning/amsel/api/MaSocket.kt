package io.github.hazymorning.amsel.api

import co.touchlab.kermit.Logger
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

internal class MaSocket(
    private val http: OkHttpClient,
    private val address: ServerAddress,
    private val patience: Duration = 3.seconds,
    private val onEvent: (MaEvent) -> Unit = {},
) {
    private val nextId = AtomicLong(1)
    private val pending = ConcurrentHashMap<String, PendingCall>()
    private val serverInfo = CompletableDeferred<ServerInfo>()
    private var socket: WebSocket? = null
    private var sockets: NotedSockets? = null

    @Volatile private var endReason: Exception? = null

    // Wall time, which goes on while the phone sleeps.
    @Volatile private var heardAt = System.currentTimeMillis()
    private val asking = Mutex()

    val closed = CompletableDeferred<Unit>()

    val route: SocketRoute? get() = sockets?.route

    suspend fun open(): ServerInfo {
        val request = Request.Builder().url(address.webSocketUrl).build()
        val client = http.forUrl(address.baseUrl)
        val noted = NotedSockets(client.socketFactory)
        if (client.isDirectTo(address.baseUrl)) sockets = noted
        socket = client.newBuilder().socketFactory(noted).build().newWebSocket(request, Listener())
        try {
            return withTimeoutOrNull(OPEN_TIMEOUT) { serverInfo.await() }
                ?: throw MaConnectionException("Could not reach $address").also(::lost)
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    suspend fun call(command: String, args: JsonObject? = null, timeout: Duration = CALL_TIMEOUT): JsonElement? {
        val id = nextId.getAndIncrement().toString()
        val call = PendingCall(command)
        val sent = TimeSource.Monotonic.markNow()
        pending[id] = call
        try {
            endReason?.let { throw it }
            val frame = buildJsonObject {
                put("message_id", id)
                put("command", command)
                if (args != null) put("args", args)
            }
            val ws = socket ?: throw MaConnectionException("Not connected")
            if (!ws.send(frame.toString())) throw MaConnectionException("Connection closed")
            val answer = withTimeoutOrNull(timeout) { call.result.await() ?: JsonNull }
                ?: throw MaConnectionException("No answer to $command")
            val took = sent.elapsedNow()
            if (isLogged(command, took)) log.i { "$command took ${took.inWholeMilliseconds} ms" }
            return answer.takeUnless { it is JsonNull }
        } catch (e: MaException) {
            log.w { if (e is MaCommandException) e.message.orEmpty() else "$command: ${e.message}" }
            throw e
        } finally {
            pending.remove(id)
        }
    }

    /**
     * A dead zone can leave a dead connection unnoticed for 40 s: one that was quiet for [patience] is asked for the
     * time, and given up when it stays silent as long again.
     */
    suspend fun answers(always: Boolean = false): Boolean = asking.withLock {
        if (endReason != null) return@withLock false
        val now = System.currentTimeMillis()
        if (!always && now - heardAt < patience.inWholeMilliseconds) return@withLock true
        try {
            call("time", timeout = patience)
        } catch (e: MaException) {
            // An error is an answer too.
        }
        if (endReason == null && heardAt >= now) return@withLock true
        socket?.cancel()
        lost(MaConnectionException("No answer from $address"))
        false
    }

    fun close() {
        socket?.close(NORMAL_CLOSURE, null)
        end(MaConnectionException("Connection closed"))
    }

    private fun lost(reason: MaException) {
        if (endReason == null) log.w(reason.cause) { "Connection lost: ${reason.message}" }
        end(reason)
    }

    private fun end(reason: Exception) {
        synchronized(this) {
            if (endReason != null) return
            endReason = reason
        }
        closed.complete(Unit)
        serverInfo.completeExceptionally(reason)
        pending.values.forEach { it.result.completeExceptionally(reason) }
    }

    private inner class Listener : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            heardAt = System.currentTimeMillis()
            val msg = try {
                parseIncoming(text)
            } catch (e: IllegalArgumentException) {
                IncomingMessage.Unknown
            }
            when (msg) {
                is IncomingMessage.ServerInfoFrame -> serverInfo.complete(msg.info)

                is IncomingMessage.Event -> onEvent(msg.event)

                // Sent after server_info when the server has no users yet; before server_info nothing says which server
                // answers.
                is IncomingMessage.Error -> if (msg.messageId == CONNECTION) {
                    lost(
                        if (serverInfo.isCompleted) {
                            MaCommandException(CONNECTION, msg.code, msg.details)
                        } else {
                            MaConnectionException("Refused before saying which server it is (${msg.code})")
                        },
                    )
                } else {
                    pending[msg.messageId]?.let {
                        it.result.completeExceptionally(MaCommandException(it.command, msg.code, msg.details))
                    }
                }

                is IncomingMessage.Result -> pending[msg.messageId]?.accept(msg.result, msg.partial)

                IncomingMessage.Unknown -> Unit
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(NORMAL_CLOSURE, null)
            lost(MaConnectionException("Closed by the server: $code $reason"))
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) =
            end(MaConnectionException("Connection closed"))

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
            lost(MaConnectionException("Connection failed", t))
    }

    private class PendingCall(val command: String) {
        val result = CompletableDeferred<JsonElement?>()
        private val parts = mutableListOf<JsonElement>()

        @Synchronized
        fun accept(chunk: JsonElement?, partial: Boolean) {
            if (partial) {
                if (chunk is JsonArray) {
                    parts.addAll(chunk)
                } else if (chunk != null) {
                    parts.add(chunk)
                }
                return
            }
            val final = when {
                parts.isEmpty() -> chunk
                chunk is JsonArray -> JsonArray(parts + chunk)
                chunk == null || chunk is JsonNull -> JsonArray(parts)
                else -> JsonArray(parts + chunk)
            }
            result.complete(final)
        }
    }

    companion object {
        val CALL_TIMEOUT = 30.seconds
        private val OPEN_TIMEOUT = 10.seconds
        private const val NORMAL_CLOSURE = 1000
        private const val CONNECTION = "connection"
        private val SLOW = 2.seconds
        private val log = Logger.withTag("Connection")

        // What someone does with a speaker, and what was slow; dragging a volume would fill the log.
        private fun isLogged(command: String, took: Duration) =
            took > SLOW || (command.startsWith("player") && "volume" !in command)
    }
}
