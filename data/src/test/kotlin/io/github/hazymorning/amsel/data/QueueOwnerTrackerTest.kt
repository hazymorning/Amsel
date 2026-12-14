package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MaEvent
import io.github.hazymorning.amsel.api.MaJson
import io.github.hazymorning.amsel.api.PlayerQueue
import io.github.hazymorning.amsel.api.fixture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QueueOwnerTrackerTest {
    private val book = "library://audiobook/2"
    private val speaker = "up65dcf249"

    private fun report(user: String): MaEvent {
        val r = fixture("2.10", "event_media_item_played__audiobook")["response"]!!.jsonObject
        val data = r["data"]!!.jsonObject + ("userid" to JsonPrimitive(user)) + ("uri" to JsonPrimitive(book))
        return MaEvent("media_item_played", book, JsonObject(data))
    }

    private fun queue(uri: String, owner: String? = null): PlayerQueue {
        val userid = owner?.let { "\"userid\": \"$it\"," }.orEmpty()
        val json = """{"queue_id": "$speaker", "state": "playing", "current_item": {"queue_item_id": "x1", $userid
            "media_item": {"item_id": "2", "provider": "library", "name": "The Long Road", "uri": "$uri",
            "media_type": "audiobook"}}}"""
        return MaJson.decodeFromString(PlayerQueue.serializer(), json)
    }

    @Test fun `a queue is the listener's its last report names, for the item it named`() = runTest {
        val events = MutableSharedFlow<MaEvent>(extraBufferCapacity = 1)
        val owners = QueueOwnerTracker(events, backgroundScope)
        owners.start()
        runCurrent()
        assertNull(owners.ownerOf(queue(book)))
        events.tryEmit(report("anna"))
        runCurrent()
        assertEquals("anna", owners.ownerOf(queue(book)))
        assertNull(owners.ownerOf(queue("library://audiobook/1")))
        events.tryEmit(report("ben"))
        runCurrent()
        assertEquals("ben", owners.ownerOf(queue(book)))
    }

    @Test fun `from schema 127 the item names its listener`() = runTest {
        val owners = QueueOwnerTracker(emptyFlow(), backgroundScope)
        assertEquals("anna", owners.ownerOf(queue(book, owner = "anna")))
    }
}
