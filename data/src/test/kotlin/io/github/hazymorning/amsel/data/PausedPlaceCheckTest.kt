package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MaEvent
import io.github.hazymorning.amsel.api.fixture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PausedPlaceCheckTest {
    private val book = "library://audiobook/2"
    private val speaker = "up65dcf249"
    private val me = "OWnaqglLZ--vYP08efZMTTbyngfxwMskpNAFwUO9EA0"

    private fun report(seconds: Int, vararg changes: Pair<String, JsonPrimitive>): MaEvent {
        val r = fixture("2.10", "event_media_item_played__audiobook")["response"]!!.jsonObject
        val data = r["data"]!!.jsonObject + ("seconds_played" to JsonPrimitive(seconds)) + changes
        return MaEvent(r["event"]!!.jsonPrimitive.content, book, JsonObject(data))
    }

    /** [rests] answers for [speaker] once the report has come; [meanwhile] runs before the check. */
    private fun TestScope.check(
        report: MaEvent,
        meanwhile: (PausedPlaceCheck) -> Unit = {},
        rests: () -> ItemPosition? = { ItemPosition(book, 664.4) },
    ): List<String> {
        val events = MutableSharedFlow<MaEvent>(extraBufferCapacity = 1)
        val saved = mutableListOf<String>()
        val place = { queueId: String -> if (queueId == speaker) rests() else null }
        val check = PausedPlaceCheck(events, { me }, place, backgroundScope) { item, name, seconds, queueId ->
            saved += "$item $name $seconds $queueId"
        }
        check.start()
        runCurrent()
        events.tryEmit(report)
        runCurrent()
        meanwhile(check)
        // Background work does not count as busy for advanceUntilIdle.
        advanceTimeBy(WAIT_MS)
        runCurrent()
        return saved
    }

    @Test fun `a pause saved ahead of where the queue rests is saved again at that place`() = runTest {
        assertEquals(listOf("$book The Lantern Road 664 $speaker"), check(report(694)))
    }

    @Test fun `a pause the report takes past the end is no finish`() = runTest {
        val finished = report(1808, "fully_played" to JsonPrimitive(true))
        assertEquals(listOf("$book The Lantern Road 664 $speaker"), check(finished))
        assertEquals(emptyList<String>(), check(finished) { ItemPosition(book, 1806.0) })
    }

    @Test fun `a mark made meanwhile is newer and stands`() = runTest {
        assertEquals(emptyList<String>(), check(report(694), meanwhile = { it.forget(book) }))
    }

    @Test fun `a report near the place stands`() = runTest {
        assertEquals(emptyList<String>(), check(report(667)))
        assertEquals(emptyList<String>(), check(report(600)))
    }

    @Test fun `nothing is saved once it plays again, holds another item or rests at its start`() = runTest {
        assertEquals(emptyList<String>(), check(report(694)) { null })
        assertEquals(emptyList<String>(), check(report(694)) { ItemPosition("x://a/1", 664.4) })
        assertEquals(emptyList<String>(), check(report(694)) { ItemPosition(book, 0.0) })
    }

    @Test fun `without a report nothing is saved`() = runTest {
        assertEquals(emptyList<String>(), check(MaEvent("queue_updated", speaker, null)))
    }

    @Test fun `another person's, no one's, another speaker's or a playing report is left alone`() = runTest {
        assertEquals(emptyList<String>(), check(report(694, "userid" to JsonPrimitive("someone"))))
        assertEquals(emptyList<String>(), check(report(694, "userid" to JsonNull)))
        assertEquals(emptyList<String>(), check(report(694, "player_id" to JsonPrimitive("kitchen"))))
        assertEquals(emptyList<String>(), check(report(694, "is_playing" to JsonPrimitive(true))))
    }

    private companion object {
        const val WAIT_MS = 20_000L
    }
}
