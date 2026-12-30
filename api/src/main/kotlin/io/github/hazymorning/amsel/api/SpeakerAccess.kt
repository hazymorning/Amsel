package io.github.hazymorning.amsel.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Has the last word on every command that makes speakers do something, whoever sends it. */
public fun interface SpeakerAccess {
    /** Returns when [speakers] may be told, else throws what the user reads. Empty means that it could be any speaker. */
    public suspend fun check(speakers: Set<String>)
}

/** Null for a command that no speaker hears. One that is not known here counts as one that any speaker could hear. */
internal fun speakersOf(command: String, args: JsonObject?): Set<String>? {
    if (command in UNHEARD || UNHEARD_DOMAINS.any(command::startsWith)) return null
    return SPEAKER_KEYS.flatMapTo(mutableSetOf()) { key -> args?.get(key).texts() }
}

private fun JsonElement?.texts(): List<String> = when (this) {
    null -> emptyList()
    is JsonArray -> flatMap { it.texts() }
    is JsonObject -> emptyList()
    else -> listOfNotNull(jsonPrimitive.contentOrNull)
}

private val SPEAKER_KEYS = listOf(
    "player_id",
    "queue_id",
    "target_player",
    "player_ids_to_add",
    "player_ids_to_remove",
    "source_queue_id",
    "target_queue_id",
)

private val UNHEARD_DOMAINS = listOf("auth/", "config/", "music/", "sendspin/")

private val UNHEARD = setOf(
    "time",
    "providers",
    "players/all",
    "players/get",
    "player_queues/all",
    "player_queues/items",
    "ai_radio/hosts/list",
    "ai_radio/queue_dj/status",
)
