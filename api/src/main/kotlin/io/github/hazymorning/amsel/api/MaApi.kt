package io.github.hazymorning.amsel.api

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.serializer

public class MaApi(internal val client: MaClient) {
    /**
     * Waits for a connection that answers, and counts them: what changed between two of them is told by no event.
     */
    public suspend fun connection(): Int {
        client.server()
        return client.connection
    }

    private val send: CommandSender = { command, args -> client.call(command, args) }

    public suspend fun createToken(name: String): String? = createToken(send, name)

    /** The server then closes every socket signed in with [token]. */
    public suspend fun revokeToken(token: String): Unit = revokeToken(send, token)

    public suspend fun logout(timeout: Duration) {
        withTimeoutOrNull(timeout) { client.call("auth/logout") }
    }

    public suspend fun schema(): Int = client.server().schemaVersion

    // Transport goes through players/cmd/*, which also covers external sources.

    public suspend fun players(): List<Player> = list("players/all", Player.serializer())

    /** Null for a player the server does not know, or no longer. */
    public suspend fun player(playerId: String): Player? =
        client.call("players/get") { put("player_id", playerId) }.decodeOrNull(Player.serializer())

    public suspend fun play(playerId: String): Unit = playerCmd("play", playerId, PLAY_TIMEOUT)

    public suspend fun pause(playerId: String): Unit = playerCmd("pause", playerId)

    public suspend fun stop(playerId: String): Unit = playerCmd("stop", playerId, PLAY_TIMEOUT)

    public suspend fun next(playerId: String): Unit = playerCmd("next", playerId, PLAY_TIMEOUT)

    public suspend fun previous(playerId: String): Unit = playerCmd("previous", playerId, PLAY_TIMEOUT)

    public suspend fun seek(playerId: String, positionSec: Int): Unit = playerCmd("seek", playerId, PLAY_TIMEOUT) {
        put("position", positionSec)
    }

    /**
     * A group or sync leader moves its members together, keeping their balance; a lone speaker takes it as
     * `volume_set`.
     */
    public suspend fun setVolume(playerId: String, level: Int): Unit =
        playerCmd("group_volume", playerId) { put("volume_level", level.coerceIn(0, 100)) }

    /** One speaker's own volume, also while it plays in a group (`volume_set`). */
    public suspend fun setOwnVolume(playerId: String, level: Int): Unit =
        playerCmd("volume_set", playerId) { put("volume_level", level.coerceIn(0, 100)) }

    /** 2.11 on; older servers answer an error. Returns when the server stops the speaker, in Unix seconds. */
    public suspend fun setSleepTimer(playerId: String, seconds: Int): Double? = client.call("players/sleep_timer/set") {
        put("player_id", playerId)
        put("seconds", seconds)
    }.number()

    public suspend fun clearSleepTimer(playerId: String) {
        client.call("players/sleep_timer/clear") { put("player_id", playerId) }
    }

    /** Never for a leader: its music goes over to one of its members. */
    public suspend fun ungroup(playerId: String): Unit = playerCmd("ungroup", playerId, PLAY_TIMEOUT)

    /**
     * The leader keeps playing. A speaker to remove that is not in the group is skipped; a leader out of reach is an
     * error.
     */
    public suspend fun setMembers(leaderId: String, add: List<String>, remove: List<String>) {
        client.call("players/cmd/set_members", PLAY_TIMEOUT) {
            put("target_player", leaderId)
            put("player_ids_to_add", add)
            put("player_ids_to_remove", remove)
        }
    }

    /** 1 to 10, or null for the server's ladder (1, 2 or 3 by level). Needs `config.core.read`. */
    public suspend fun volumeStep(): Int? = client.call("config/core/get_value") {
        put("domain", "players")
        put("key", "volume_step")
    }.number()?.toInt()?.takeIf { it > 0 }

    public suspend fun volumeUp(playerId: String): Unit = playerCmd("group_volume_up", playerId)

    public suspend fun volumeDown(playerId: String): Unit = playerCmd("group_volume_down", playerId)

    public suspend fun queues(): List<PlayerQueue> = list("player_queues/all", PlayerQueue.serializer())

    /** In play order, played items included. */
    public suspend fun queueItems(queueId: String, offset: Int, limit: Int = PAGE): ItemPage<QueueItem> =
        page("player_queues/items", QueueItem.serializer(), offset, limit) { put("queue_id", queueId) }

    /** Returns only once playback starts, which can take tens of seconds: call from an app-wide scope. */
    public suspend fun playMedia(
        queueId: String,
        uris: List<String>,
        option: QueueOption = QueueOption.Replace,
        startItem: String? = null,
        shuffle: Boolean = false,
    ): Unit = queueCmd("play_media", queueId, PLAY_TIMEOUT) {
        put("media", uris)
        put("option", option.api)
        startItem?.let { put("start_item", it) }
        // Left out, the queue's own shuffle setting applies, still on after an earlier Shuffle.
        if (option == QueueOption.Replace) put("shuffle", shuffle)
    }

    /**
     * With [play] false the target takes Up next at the same position without playing. Before [Schema.ITEM_OWNER] the
     * target counts for whoever played there last: this user adds [current] there first, which makes it theirs.
     */
    public suspend fun transfer(
        sourceQueueId: String,
        targetQueueId: String,
        play: Boolean = true,
        current: String? = null,
    ) {
        if (current != null && schema() < Schema.ITEM_OWNER) {
            clearQueue(targetQueueId)
            try {
                playMedia(targetQueueId, listOf(current), QueueOption.Add)
            } catch (e: MaCommandException) {
                // Not one of this user's items: it moves as before, for the target's last listener.
            }
        }
        client.call("player_queues/transfer", PLAY_TIMEOUT) {
            put("source_queue_id", sourceQueueId)
            put("target_queue_id", targetQueueId)
            put("auto_play", play)
        }
    }

    public suspend fun clearQueue(queueId: String): Unit = queueCmd("clear", queueId)

    public suspend fun playIndex(queueId: String, queueItemId: String): Unit =
        queueCmd("play_index", queueId, PLAY_TIMEOUT) { put("index", queueItemId) }

    /**
     * Positive moves down, negative up, 0 to the front of what is coming. Refused for an item the speaker already
     * holds.
     */
    public suspend fun moveItem(queueId: String, queueItemId: String, shift: Int): Unit =
        queueCmd("move_item", queueId) {
            put("queue_item_id", queueItemId)
            put("pos_shift", shift)
        }

    public suspend fun deleteItem(queueId: String, queueItemId: String): Unit =
        queueCmd("delete_item", queueId) { put("item_id_or_index", queueItemId) }

    public suspend fun setShuffle(queueId: String, enabled: Boolean): Unit =
        queueCmd("shuffle", queueId) { put("shuffle_enabled", enabled) }

    public suspend fun setRepeat(queueId: String, mode: RepeatMode): Unit =
        queueCmd("repeat", queueId) { put("repeat_mode", mode.api) }

    /** The server's clock in epoch seconds, to extrapolate positions. */
    public suspend fun serverTime(): Double? = client.call("time").number()

    public suspend fun pairWebPlayer(pairingToken: String) {
        client.call("sendspin/pair_web_player") { put("pairing_token", pairingToken) }
    }

    /** `{role: [scope, ...]}` */
    public suspend fun scopes(): Map<String, List<String>> =
        client.call("auth/scopes").decodeOrNull(serializer<Map<String, List<String>>>()).orEmpty()

    private suspend fun playerCmd(
        name: String,
        playerId: String,
        timeout: Duration = MaSocket.CALL_TIMEOUT,
        extra: JsonObjectBuilder.() -> Unit = {},
    ) {
        client.call("players/cmd/$name", timeout) {
            put("player_id", playerId)
            extra()
        }
    }

    private suspend fun queueCmd(
        name: String,
        queueId: String,
        timeout: Duration = MaSocket.CALL_TIMEOUT,
        extra: JsonObjectBuilder.() -> Unit = {},
    ) {
        client.call("player_queues/$name", timeout) {
            put("queue_id", queueId)
            extra()
        }
    }

    internal suspend fun <T> list(
        command: String,
        serializer: KSerializer<T>,
        timeout: Duration = MaSocket.CALL_TIMEOUT,
        build: JsonObjectBuilder.() -> Unit = {},
    ): List<T> = (client.call(command, timeout, build) as? JsonArray)?.decodeAll(serializer).orEmpty()

    internal suspend fun items(
        command: String,
        timeout: Duration = MaSocket.CALL_TIMEOUT,
        build: JsonObjectBuilder.() -> Unit,
    ): List<MediaItem> = list(command, MediaItem.serializer(), timeout, build)

    /** Counted before decoding: an item that does not decode must not end the listing. */
    internal suspend fun <T> page(
        command: String,
        serializer: KSerializer<T>,
        offset: Int,
        limit: Int,
        timeout: Duration = MaSocket.CALL_TIMEOUT,
        build: JsonObjectBuilder.() -> Unit,
    ): ItemPage<T> {
        val page = client.call(command, timeout) {
            build()
            put("offset", offset)
            put("limit", limit)
        } as? JsonArray ?: JsonArray(emptyList())
        return ItemPage(page.decodeAll(serializer), complete = page.size < limit, next = offset + page.size)
    }

    internal suspend fun <T> listAll(
        command: String,
        serializer: KSerializer<T>,
        build: JsonObjectBuilder.() -> Unit,
    ): List<T> {
        val all = mutableListOf<T>()
        var page = ItemPage<T>(emptyList(), complete = false, next = 0)
        while (!page.complete) {
            page = page(command, serializer, page.next, PAGE, build = build)
            all += page.items
        }
        return all
    }

    public companion object {
        public const val PAGE: Int = 500

        /**
         * A play action waits up to 120 s for its group's playback lock and again for its own; giving up sooner would
         * report a failure for a command the server still carries out.
         */
        private val PLAY_TIMEOUT = 250.seconds
    }
}

internal fun JsonObjectBuilder.put(key: String, values: List<String>) {
    put(key, JsonArray(values.map(::JsonPrimitive)))
}

internal fun JsonObjectBuilder.ids(itemId: String, provider: String) {
    put("item_id", itemId)
    put("provider_instance_id_or_domain", provider)
}

/**
 * 2.10 streams a long playlist or podcast whole; 2.11 fetches all of it from the provider before it answers the first
 * page.
 */
internal val STREAM_TIMEOUT = 90.seconds

internal suspend fun <T> JsonArray.decodeAll(serializer: KSerializer<T>): List<T> =
    withContext(Dispatchers.Default) { mapNotNull { decodeLeniently(serializer, it) } }

internal suspend fun <T> JsonElement?.decodeOrNull(serializer: KSerializer<T>): T? {
    if (this == null || this is JsonNull) return null
    val element = this
    return withContext(Dispatchers.Default) { decodeLeniently(serializer, element) }
}

/** Unless [complete], [next] also counts the items that did not decode, so the following page repeats none. */
public data class ItemPage<T>(val items: List<T>, val complete: Boolean, val next: Int)

internal fun <T> List<T>.pageFrom(offset: Int): ItemPage<T> {
    val rest = drop(offset)
    return ItemPage(rest, complete = true, next = offset + rest.size)
}
