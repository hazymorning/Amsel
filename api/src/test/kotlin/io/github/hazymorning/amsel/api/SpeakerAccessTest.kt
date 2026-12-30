package io.github.hazymorning.amsel.api

import java.net.InetAddress
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerAccessTest {
    private class Refused : MaException("Not now")

    private val forSpeakers = listOf<Pair<Set<String>, suspend (MaApi) -> Unit>>(
        setOf("a") to { it.play("a") },
        setOf("a") to { it.pause("a") },
        setOf("a") to { it.stop("a") },
        setOf("a") to { it.next("a") },
        setOf("a") to { it.previous("a") },
        setOf("a") to { it.seek("a", 30) },
        setOf("a") to { it.setVolume("a", 30) },
        setOf("a") to { it.setOwnVolume("a", 30) },
        setOf("a") to { it.volumeUp("a") },
        setOf("a") to { it.volumeDown("a") },
        setOf("a") to { it.setSleepTimer("a", 60) },
        setOf("a") to { it.clearSleepTimer("a") },
        setOf("a") to { it.ungroup("a") },
        setOf("a", "b", "c") to { it.setMembers("a", add = listOf("b"), remove = listOf("c")) },
        setOf("a") to { it.playMedia("a", listOf("library://audiobook/1")) },
        setOf("a", "b") to { it.transfer("a", "b") },
        setOf("a") to { it.clearQueue("a") },
        setOf("a") to { it.playIndex("a", "item") },
        setOf("a") to { it.moveItem("a", "item", 1) },
        setOf("a") to { it.deleteItem("a", "item") },
        setOf("a") to { it.setShuffle("a", true) },
        setOf("a") to { it.setRepeat("a", RepeatMode.All) },
        setOf("a") to { it.setQueueDj("a", "host") },
    )

    private fun withAccess(access: SpeakerAccess, block: suspend (MaApi, FakeMaServer) -> Unit) =
        withFakeApi("2.11", { _, _ -> listOf(FakeMaServer.result(null)) }, speakerAccess = access) { api, fake ->
            block(api, fake)
        }

    private fun FakeMaServer.commands() =
        received.map { it.getValue("command").jsonPrimitive.content } - setOf("auth", "time")

    @Test fun `nothing a speaker would do is sent when it may not be`() {
        val asked = mutableListOf<Set<String>>()
        val refusing = SpeakerAccess {
            asked += it
            throw Refused()
        }
        withAccess(refusing) { api, fake ->
            for ((speakers, command) in forSpeakers) {
                assertTrue(failureOf { command(api) } is Refused)
                assertEquals(speakers, asked.last())
            }
            assertEquals(forSpeakers.size, asked.size)
            assertEquals(emptyList<String>(), fake.commands())
        }
    }

    @Test fun `everything is sent when it may be`() = withAccess(everySpeaker) { api, fake ->
        for ((_, command) in forSpeakers) command(api)
        assertEquals(forSpeakers.size, fake.commands().size)
    }

    @Test fun `what no speaker hears needs no leave`() = withAccess({ throw Refused() }) { api, fake ->
        val book = requireNotNull(ItemUri.parse("library://audiobook/1"))
        api.players()
        api.player("a")
        api.queues()
        api.queueItems("a", 0)
        api.queueDjs()
        api.search("a")
        api.savePlace(book, "Book", 30, queueId = "a")
        api.pairWebPlayer("token")
        api.volumeStep()
        assertEquals(9, fake.commands().size)
    }

    @Test fun `a command not known here could be for any speaker`() {
        assertEquals(emptySet<String>(), speakersOf("announcements/play", null))
        assertNull(speakersOf("time", null))
    }

    @Test fun `the connection names both its ends`() = withAccess(everySpeaker) { api, _ ->
        val here = InetAddress.getByName("127.0.0.1")
        assertEquals(SocketRoute(here, here), (api.client.state.value as ConnectionState.Connected).route)
    }
}
