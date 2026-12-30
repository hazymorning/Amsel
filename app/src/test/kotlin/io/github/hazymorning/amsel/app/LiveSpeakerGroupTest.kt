package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.api.fakeSpeakers
import io.github.hazymorning.amsel.api.libraryItems
import io.github.hazymorning.amsel.api.syncGroups
import io.github.hazymorning.amsel.api.waitFor
import io.github.hazymorning.amsel.api.withLiveApi
import io.github.hazymorning.amsel.data.SpeakerRepository
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSpeakerGroupTest {
    private class Live(
        val api: MaApi,
        val speakers: SpeakerRepository,
        val groups: SpeakerGroupController,
        val sent: List<String>,
        names: Map<String, String>,
    ) {
        val kitchen = names.getValue("Kitchen")
        val living = names.getValue("Living Room")
        val bath = names.getValue("Bathroom")

        fun grouped() = speakers.players.value.values.filter { it.syncedTo != null || it.groupMembers.isNotEmpty() }

        fun letGo() = sent.flatMap { it.substringAfter("-[").removeSuffix("]").split(", ") }.filter { it.isNotEmpty() }
    }

    @Test fun `a group made and let go at once is gone for good`() = live {
        val others = listOf(living, bath)
        groups.set(kitchen, add = others, remove = emptyList())
        assertEquals(others.toSet(), groups.playOnNow(kitchen).members)

        // Ungroup, a moment after Done: the server has named one of the speakers that joined, if any.
        delay(TAP_MS)
        groups.ungroupAll()
        assertFalse(groups.playOnNow(kitchen).grouped)

        // Every speaker that joined is asked to leave once, in as many commands as the server takes to name them.
        until { letGo().sorted() == others.sorted() }
        until { grouped().isEmpty() }
        delay(QUIET_MS)
        assertEquals(emptyList<String>(), grouped().map { it.shownName })
        assertFalse(groups.playOnNow(kitchen).grouped)
        assertEquals(others.sorted(), letGo().sorted())
    }

    @Test fun `a group is let go while another speaker is in use, and its leader plays on`() = live {
        try {
            api.playMedia(kitchen, listOf(api.libraryItems(MediaType.Album).first().uri))
            api.setRepeat(kitchen, RepeatMode.All)
            groups.set(kitchen, add = listOf(living), remove = emptyList())
            until { speakers.players.value.syncGroups() == mapOf(kitchen to setOf(living)) }
            // The group step is the group's, whichever speaker is in use.
            assertEquals(kitchen, groups.playOnNow(bath).leader?.id)

            groups.ungroupAll()
            until { grouped().isEmpty() }
            delay(QUIET_MS)
            assertEquals(emptyList<String>(), grouped().map { it.shownName })
            assertEquals(listOf("$kitchen +[$living] -[]", "$kitchen +[] -[$living]"), sent)
            assertTrue(api.queues().first { it.queueId == kitchen }.isPlaying)
        } finally {
            api.setRepeat(kitchen, RepeatMode.Off)
            api.clearQueue(kitchen)
        }
    }

    @Test fun `a speaker let go a moment ago is not asked to leave again with the rest`() = live {
        groups.set(kitchen, add = listOf(living, bath), remove = emptyList())
        until { speakers.players.value.syncGroups() == mapOf(kitchen to setOf(living, bath)) }

        // Its leader goes on listing it a while, and asking it to leave again then is an error.
        // See docs/API-NOTES.md, "Player commands".
        groups.set(kitchen, add = emptyList(), remove = listOf(living))
        delay(TAP_MS)
        groups.ungroupAll()
        until { grouped().isEmpty() }
        delay(QUIET_MS)
        assertEquals(emptyList<String>(), grouped().map { it.shownName })
        assertEquals(listOf(living, bath), letGo())
    }

    // The server names a group's speakers seconds apart (docs/API-NOTES.md, "Player commands").
    private suspend fun until(done: () -> Boolean) = waitFor(timeoutMs = 30_000) { done().takeIf { it } }

    private fun live(block: suspend Live.() -> Unit) = withLiveApi { api, client ->
        val names = api.fakeSpeakers()
        val speakers = SpeakerRepository(api, elapsedRealtime = { System.nanoTime() / NANOS_PER_MS }, this)
        launch { client.events.collect(speakers::onEvent) }
        speakers.refresh()
        val sent = CopyOnWriteArrayList<String>()
        val messages = MessageController(MutableStateFlow(true))
        val groups = SpeakerGroupController(
            speakers.players,
            speakers.loads,
            listed = MutableStateFlow(emptyList()),
            phoneId = MutableStateFlow(null),
            away = MutableStateFlow(false),
            nameOf = { it },
            messages,
            scope = this,
        ) { leader, add, remove ->
            sent += "$leader +$add -$remove"
            api.setMembers(leader, add, remove)
        }
        try {
            Live(api, speakers, groups, sent, names).block()
            assertEquals(emptyList<Message>(), messages.pending.value)
        } finally {
            speakers.players.value.syncGroups().forEach { (leader, members) ->
                api.setMembers(leader, emptyList(), members.toList())
            }
        }
    }

    private companion object {
        // A quick tap on Ungroup after Done.
        const val TAP_MS = 700L

        const val QUIET_MS = 6_000L

        const val NANOS_PER_MS = 1_000_000L
    }
}
