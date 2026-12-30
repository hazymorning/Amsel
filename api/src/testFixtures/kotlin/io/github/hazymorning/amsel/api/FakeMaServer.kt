package io.github.hazymorning.amsel.api

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

fun fixture(version: String, name: String): JsonObject {
    val stream = FakeMaServer::class.java.getResourceAsStream("/fixtures/$version/$name.json")
        ?: error("No fixture $version/$name")
    return MaJson.parseToJsonElement(stream.bufferedReader().readText()).jsonObject
}

fun <T> decodeList(version: String, name: String, serializer: KSerializer<T>): List<T> =
    decodeOne(version, name, ListSerializer(serializer))

fun <T> decodeOne(version: String, name: String, serializer: KSerializer<T>): T {
    val response = fixture(version, name).getValue("response").jsonObject
    return MaJson.decodeFromJsonElement(serializer, response.getValue("result"))
}

/** Fails for a command [speakersOf] does not know, as away from home it is never sent. */
val everySpeaker: SpeakerAccess = SpeakerAccess { check(it.isNotEmpty()) { "Which speakers hear this command?" } }

/** [handler] answers every command but `auth`. What [block] starts in its scope ends with the connection. */
fun withFakeApi(
    version: String,
    handler: (command: String, args: JsonObject?) -> List<JsonObject>,
    signIn: () -> JsonObject = { FakeMaServer.recorded(version, "auth") },
    speakerAccess: SpeakerAccess = everySpeaker,
    block: suspend CoroutineScope.(MaApi, FakeMaServer) -> Unit,
): Unit = runBlocking {
    val fake = FakeMaServer(fixture(version, "server_info").getValue("response")) { command, args ->
        if (command == "auth") listOf(signIn()) else handler(command, args)
    }
    fake.use {
        withConnection(fake.address, "token", fake.serverId, speakerAccess) { client -> block(MaApi(client), fake) }
    }
}

internal suspend fun withConnection(
    address: ServerAddress,
    token: String,
    serverId: String,
    speakerAccess: SpeakerAccess = everySpeaker,
    block: suspend CoroutineScope.(MaClient) -> Unit,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val client = MaClient(OkHttpClient(), scope, speakerAccess)
    try {
        client.start(address, token, serverId)
        withTimeout(15_000) { client.state.filterIsInstance<ConnectionState.Connected>().first() }
        scope.block(client)
    } finally {
        client.stop()
        scope.cancel()
    }
}

/** Sends [first], then [serverInfo], on connect; [handler]'s frames get the command's message_id. */
class FakeMaServer(
    private val serverInfo: JsonElement = fixture("2.10", "server_info")["response"]!!,
    private val first: List<JsonObject> = emptyList(),
    private val handler: (command: String, args: JsonObject?) -> List<JsonObject>,
) : AutoCloseable {
    val server: MockWebServer = MockWebServer()
    val received: CopyOnWriteArrayList<JsonObject> = CopyOnWriteArrayList<JsonObject>()
    private val sockets = CopyOnWriteArrayList<WebSocket>()

    init {
        server.start()
        repeat(10) { server.enqueue(MockResponse.Builder().webSocketUpgrade(listener()).build()) }
    }

    val address: ServerAddress get() = ServerAddress(server.url("/"))

    val serverId: String get() = serverInfo.jsonObject.getValue("server_id").jsonPrimitive.content

    fun push(event: JsonObject): Unit = sockets.forEach { it.send(event.toString()) }

    fun args(command: String): JsonObject =
        received.last { it["command"]?.jsonPrimitive?.content == command }.getValue("args").jsonObject

    fun dropConnections(): Unit = sockets.forEach { it.close(1011, "restarting") }

    private fun listener() = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            sockets += webSocket
            first.forEach { webSocket.send(it.toString()) }
            webSocket.send(serverInfo.toString())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val msg = MaJson.parseToJsonElement(text).jsonObject
            received += msg
            val id = msg["message_id"]!!.jsonPrimitive.content
            val command = msg["command"]!!.jsonPrimitive.content
            handler(command, msg["args"] as? JsonObject).forEach { frame ->
                webSocket.send(JsonObject(frame + ("message_id" to JsonPrimitive(id))).toString())
            }
        }
    }

    override fun close() {
        sockets.forEach { it.close(1000, null) }
        server.close()
    }

    companion object {
        fun result(value: JsonElement?, partial: Boolean = false) = buildJsonObject {
            put("result", value ?: kotlinx.serialization.json.JsonNull)
            put("partial", partial)
        }

        fun error(code: Int, details: String) = buildJsonObject {
            put("error_code", code)
            put("details", details)
        }

        fun recorded(version: String, name: String): JsonObject {
            val response = fixture(version, name)["response"]!!.jsonObject
            return JsonObject(response - "message_id")
        }
    }
}
