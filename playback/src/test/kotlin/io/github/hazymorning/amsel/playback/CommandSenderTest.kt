package io.github.hazymorning.amsel.playback

import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.MaConnectionException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommandSenderTest {
    private object Phone : LocalOutput {
        override val id = "phone"

        override fun hold(held: Boolean) = Unit

        override suspend fun awaitConnected() = id
    }

    private val calls = mutableListOf<String>()
    private val noted = NotedCommands(calls)
    private val failures = mutableListOf<CommandFailure>()

    private fun TestScope.play(external: Boolean, commands: SpeakerCommands = noted) {
        val snapshots = MutableStateFlow<SpeakerSnapshot?>(null)
        CommandSender("phone", snapshots, commands, Phone, failures::add, backgroundScope)
            .send(external, confirm = { true }, timeoutMs = 0) { play(it) }
        runCurrent()
    }

    @Test fun `asked from outside This phone leaves its group first, asked by Amsel it plays with it`() = runTest {
        play(external = true)
        play(external = false)
        assertEquals(listOf("leave_group on phone", "play on phone", "play on phone"), calls)
    }

    @Test fun `still in its group This phone is told nothing, and Retry leaves it first too`() = runTest {
        var refusal: MaConnectionException? = MaConnectionException("Not connected")
        val commands = object : SpeakerCommands by noted {
            override suspend fun leaveGroup(playerId: String) {
                refusal?.let { throw it }
                noted.leaveGroup(playerId)
            }
        }
        play(external = true, commands)
        assertEquals(emptyList<String>(), calls)
        refusal = null
        checkNotNull(failures.single().retry).invoke()
        runCurrent()
        assertEquals(listOf("leave_group on phone", "play on phone"), calls)
    }

    // A car presses play each time it connects.
    @Test fun `nothing to play is a message only where the user asked`() = runTest {
        val empty = object : SpeakerCommands by noted {
            override suspend fun play(playerId: String) =
                throw MaCommandException("players/cmd/play", MaCommandException.ERROR_QUEUE_EMPTY, "Queue is empty")
        }
        play(external = true, empty)
        assertTrue(failures.isEmpty())
        play(external = false, empty)
        assertEquals(1, failures.size)
    }
}
