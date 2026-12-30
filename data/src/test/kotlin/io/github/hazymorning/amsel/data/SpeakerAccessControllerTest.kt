package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.ConnectionState
import io.github.hazymorning.amsel.api.FakeMaServer
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MaClient
import io.github.hazymorning.amsel.api.everySpeaker
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.api.withFakeApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SpeakerAccessControllerTest {
    private val networks = MutableStateFlow(emptyList<LocalNetwork>())
    private val none = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    private val announced = MutableStateFlow("somebody else's")
    private val inFront = MutableStateFlow(true)
    private var players = listOf(player(PHONE), player(KITCHEN), player(BEDROOM))
    private var staysGrouped = false

    private class Household(val access: SpeakerAccessController, val api: MaApi, val fake: FakeMaServer) {
        /** What reached the server of all that a speaker hears. */
        val told: List<String>
            get() = fake.received.mapNotNull { frame ->
                val command = frame.getValue("command").jsonPrimitive.content
                val player = (frame["args"] as? JsonObject)?.get("player_id")?.jsonPrimitive?.content
                "${command.substringAfterLast('/')} $player".takeIf { command.startsWith("players/cmd/") }
            }
    }

    private fun CoroutineScope.detector() = HomeNetworkDetector(
        networks,
        connection = none,
        reading = none,
        serverId = MutableStateFlow(OURS),
        inFront,
        announcedOn = { announced },
        scope = this,
    )

    private fun household(allowed: Boolean = false, block: suspend Household.() -> Unit) {
        lateinit var access: SpeakerAccessController
        val handler = { command: String, _: JsonObject? ->
            val answer = when {
                command == "players/all" -> FakeMaServer.result(JsonArray(players))
                command == "player_queues/all" -> FakeMaServer.result(JsonArray(emptyList()))
                staysGrouped && command == "players/cmd/ungroup" -> FakeMaServer.error(11, "No answer")
                else -> FakeMaServer.result(null)
            }
            listOf(answer)
        }
        withFakeApi("2.11", handler, speakerAccess = { access.check(it) }) { api, fake ->
            val prefs = PrefsStore(RuntimeEnvironment.getApplication(), this)
            prefs.setPhonePlayerId(PHONE)
            prefs.setSpeakersFromAway(allowed)
            val groups = GroupMembership(api, SpeakerRepository(api, { 0 }, this))
            access = SpeakerAccessController(prefs, detector(), groups, inFront, this)
            Household(access, api, fake).block()
        }
    }

    private fun player(id: String, syncedTo: String? = null) = buildJsonObject {
        put("player_id", id)
        put("name", id)
        put("available", true)
        put("synced_to", syncedTo?.let(::JsonPrimitive) ?: JsonNull)
    }

    private fun arriveHome() {
        networks.value = listOf(LocalNetwork(1, emptySet()))
        announced.value = OURS
    }

    @Test fun `away from home no speaker is told anything, however it is asked`() = household {
        assertTrue(failureOf { api.play(KITCHEN) } is AwayFromHomeException)
        assertTrue(failureOf { api.pause(KITCHEN) } is AwayFromHomeException)
        assertTrue(failureOf { api.playMedia(KITCHEN, listOf("library://audiobook/1")) } is AwayFromHomeException)
        assertTrue(failureOf { api.transfer(PHONE, KITCHEN) } is AwayFromHomeException)
        assertTrue(failureOf { api.setMembers(PHONE, add = listOf(KITCHEN), remove = emptyList()) } != null)
        assertTrue(failureOf { api.setVolume(KITCHEN, 30) } is AwayFromHomeException)
        assertEquals(emptyList<String>(), told)
        assertTrue(fake.received.none { it.getValue("command").jsonPrimitive.content.startsWith("player_queues/p") })
    }

    @Test fun `somebody else's Wi-Fi is not home either`() {
        networks.value = listOf(LocalNetwork(1, emptySet()))
        household {
            assertTrue(failureOf { api.play(KITCHEN) } is AwayFromHomeException)
            assertEquals(emptyList<String>(), told)
        }
    }

    @Test fun `at home, and from anywhere once allowed, the speakers obey`() {
        household(allowed = true) {
            api.play(KITCHEN)
            assertEquals(listOf("play $KITCHEN"), told)
        }
        arriveHome()
        household {
            api.play(KITCHEN)
            assertEquals(listOf("play $KITCHEN"), told)
        }
    }

    @Test fun `This phone plays anywhere`() = household {
        api.play(PHONE)
        api.pause(PHONE)
        assertEquals(listOf("play $PHONE", "pause $PHONE"), told)
    }

    // Grouped, the speakers at home would play what the phone is asked for.
    @Test fun `away from home This phone leaves its group before it does anything`() {
        players = listOf(player(PHONE, syncedTo = KITCHEN), player(KITCHEN), player(BEDROOM))
        household {
            api.play(PHONE)
            assertEquals(listOf("ungroup $PHONE", "play $PHONE"), told)
        }
        players = listOf(player(PHONE), player(KITCHEN, syncedTo = PHONE), player(BEDROOM))
        household {
            api.play(PHONE)
            assertEquals(listOf("set_members null", "play $PHONE"), told)
            val removed = fake.args("players/cmd/set_members")["player_ids_to_remove"]
            assertEquals(JsonArray(listOf(JsonPrimitive(KITCHEN))), removed)
        }
    }

    @Test fun `still in the group, This phone does nothing`() {
        players = listOf(player(PHONE, syncedTo = KITCHEN), player(KITCHEN))
        staysGrouped = true
        household {
            assertNotNull(failureOf { api.play(PHONE) })
            assertEquals(listOf("ungroup $PHONE"), told)
        }
    }

    @Test fun `at home This phone stays in its group`() {
        arriveHome()
        players = listOf(player(PHONE, syncedTo = KITCHEN), player(KITCHEN))
        household {
            api.play(PHONE)
            assertEquals(listOf("play $PHONE"), told)
        }
    }

    @Test fun `what was asked for at home is still done after the phone has left`() = household {
        access.askedAtHome { api.pause(KITCHEN) }
        assertEquals(listOf("pause $KITCHEN"), told)
        assertTrue(failureOf { api.pause(KITCHEN) } is AwayFromHomeException)
    }

    private fun displayed(block: suspend TestScope.(SpeakerAccessController, PrefsStore) -> Unit) = runTest {
        val prefs = PrefsStore(RuntimeEnvironment.getApplication(), backgroundScope)
        prefs.setSpeakersFromAway(false)
        prefs.prefs.first { it?.speakersFromAway == false }
        val api = MaApi(MaClient(OkHttpClient(), backgroundScope, everySpeaker))
        val groups = GroupMembership(api, SpeakerRepository(api, { 0 }, backgroundScope))
        block(SpeakerAccessController(prefs, backgroundScope.detector(), groups, inFront, backgroundScope), prefs)
    }

    @Test fun `the screen follows at once when the Wi-Fi goes, and when it is back`() = displayed { access, _ ->
        arriveHome()
        advanceTimeBy(1_100)
        assertEquals(false, access.away.value)
        networks.value = emptyList()
        runCurrent()
        assertEquals(true, access.away.value)
        networks.value = listOf(LocalNetwork(1, emptySet()))
        runCurrent()
        assertEquals(false, access.away.value)
    }

    @Test fun `in the background a Wi-Fi that drops for a moment changes nothing`() = displayed { access, _ ->
        arriveHome()
        advanceTimeBy(1_100)
        inFront.value = false
        networks.value = emptyList()
        advanceTimeBy(15_000)
        assertEquals(false, access.away.value)
        networks.value = listOf(LocalNetwork(1, emptySet()))
        advanceTimeBy(30_000)
        assertEquals(false, access.away.value)
        networks.value = emptyList()
        advanceTimeBy(20_100)
        assertEquals(true, access.away.value)
    }

    @Test fun `whoever opens the app during such a gap sees it at once`() = displayed { access, _ ->
        arriveHome()
        advanceTimeBy(1_100)
        inFront.value = false
        networks.value = emptyList()
        advanceTimeBy(5_000)
        assertEquals(false, access.away.value)
        inFront.value = true
        runCurrent()
        assertEquals(true, access.away.value)
    }

    @Test fun `on the road only This phone is offered, at once and until the speakers are allowed`() =
        displayed { access, prefs ->
            runCurrent()
            assertEquals(true, access.away.value)
            prefs.setSpeakersFromAway(true)
            prefs.prefs.first { it?.speakersFromAway == true }
            runCurrent()
            assertEquals(false, access.away.value)
        }

    private companion object {
        const val OURS = "ours"
        const val PHONE = "phone"
        const val KITCHEN = "kitchen"
        const val BEDROOM = "bedroom"
    }
}
