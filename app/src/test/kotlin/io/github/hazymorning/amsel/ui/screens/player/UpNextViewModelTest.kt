package io.github.hazymorning.amsel.ui.screens.player

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.hazymorning.amsel.api.FakeMaServer
import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.MaEvent
import io.github.hazymorning.amsel.api.withFakeApi
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.UpNextEdit
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.SpeakerRepository
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpNextViewModelTest {
    private val messages = MessageController(MutableStateFlow(true))
    private val sheet = MutableSharedFlow<UpNextEdit>(extraBufferCapacity = 1)
    private val beforePlay = mutableListOf<String>()

    @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

    @After fun reset() = Dispatchers.resetMain()

    /** [playing] is what the server said of Kitchen's queue before Up next opens. */
    private fun withUpNext(
        answer: (command: String, args: JsonObject?) -> List<JsonObject>?,
        signIn: () -> JsonObject = { FakeMaServer.recorded("2.10", "auth") },
        playing: JsonObject? = null,
        block: suspend (UpNextViewModel, FakeMaServer) -> Unit,
    ) = withFakeApi(
        "2.10",
        { command, args -> answer(command, args) ?: listOf(FakeMaServer.result(null)) },
        signIn,
    ) { api, fake ->
        val speakers = SpeakerRepository(api, { 0L }, TestScope())
        if (playing != null) speakers.onEvent(MaEvent("queue_updated", "kitchen", playing))
        val appScope = this
        val factory = viewModelFactory {
            initializer {
                UpNextViewModel(
                    "kitchen",
                    api,
                    speakers,
                    MutableStateFlow(SessionState.Waiting(null)),
                    UiMapper { null },
                    messages,
                    appScope,
                    beforePlay::add,
                    sheet,
                    queueNext = {},
                )
            }
        }
        val store = ViewModelStore()
        try {
            val vm = ViewModelProvider.create(store, factory)[UpNextViewModel::class]
            launch(Dispatchers.Unconfined) { vm.state.collect {} }
            block(vm, fake)
        } finally {
            store.clear()
        }
    }

    private fun recordedItems(command: String): List<JsonObject>? {
        val items = FakeMaServer.recorded("2.10", "player_queues_items__after_add")
        return listOf(items).takeIf { command == "player_queues/items" }
    }

    private suspend fun UpNextViewModel.shows(seen: (UpNextUiState) -> Boolean) =
        withTimeout(5000) { state.first(seen) }

    @Test fun `loads, moves and removes with the server catching up`() =
        withUpNext({ command, _ -> recordedItems(command) }) { vm, fake ->
            val loaded = vm.shows { it.items.isNotEmpty() }
            assertFalse(loaded.loading)
            val ids = loaded.items.map { it.id }

            vm.move(ids.last(), 0)
            vm.shows { it.items.first().id == ids.last() }
            vm.remove(ids.first())
            vm.shows { state -> state.items.none { it.id == ids.first() } }
            // The ⋮ sheet's Remove from Up next shows at once too, made by Up next itself.
            sheet.emit(UpNextEdit.Remove(ids[2]))
            vm.shows { state -> state.items.none { it.id == ids[2] } }
            withTimeout(5000) {
                while (fake.received.none {
                        it["command"]!!.jsonPrimitive.content == "player_queues/delete_item"
                    }
                ) {
                    delay(50)
                }
            }
            val move = fake.args("player_queues/move_item")
            assertEquals(-(ids.size - 1), move["pos_shift"]!!.jsonPrimitive.int)
            // Tapping a song releases This phone's hold before the server starts it.
            vm.play(ids[1])
            assertEquals(listOf("kitchen"), beforePlay)
            // The tapped row stays current until the server reports it, whatever else the queue says.
            val playing = vm.shows { state -> state.items.any { it.isCurrent } }
            assertEquals(ids[1], playing.items.single { it.isCurrent }.id)
        }

    @Test fun `a removal lost with the connection comes back, and Retry sends it again`() {
        // The removal never arrives, and the server stays out of reach after: nothing can be read again.
        val lost = CompletableDeferred<Unit>()
        val answer = { command: String, _: JsonObject? ->
            if (command == "player_queues/delete_item") {
                lost.complete(Unit)
                emptyList()
            } else {
                recordedItems(command)
            }
        }
        val signIn = {
            if (lost.isCompleted) {
                FakeMaServer.error(MaCommandException.ERROR_INVALID_TOKEN, "Gone")
            } else {
                FakeMaServer.recorded("2.10", "auth")
            }
        }
        withUpNext(answer, signIn) { vm, fake ->
            val ids = vm.shows { it.items.isNotEmpty() }.items.map { it.id }
            vm.remove(ids.last())
            lost.await()
            fake.dropConnections()
            val said = withTimeout(5000) { messages.pending.first { it.isNotEmpty() } }
            assertEquals(ids, vm.shows { it.items.size == ids.size }.items.map { it.id })
            // Retry finds the row and sends the removal again, which fails again here.
            said.single().retry?.invoke()
            withTimeout(5000) { messages.pending.first { it.size == 2 } }
        }
    }

    @Test fun `a long queue opens around the song that plays and loads the rest at either end`() {
        val total = 560
        fun item(i: Int) = buildJsonObject {
            put("queue_id", "kitchen")
            put("queue_item_id", "q$i")
            put("name", "Song $i")
        }
        val pages = { command: String, args: JsonObject? ->
            if (command == "player_queues/items") {
                val offset = args!!["offset"]!!.jsonPrimitive.int
                val limit = args["limit"]!!.jsonPrimitive.int
                val page = (offset until minOf(offset + limit, total)).map(::item)
                listOf(FakeMaServer.result(JsonArray(page)))
            } else {
                null
            }
        }
        val queue = buildJsonObject {
            put("queue_id", "kitchen")
            put("items", total)
            put("current_index", 520)
            put("current_item", item(520))
        }
        withUpNext(pages, playing = queue) { vm, _ ->
            val opened = vm.shows { it.items.isNotEmpty() }
            assertEquals(470, opened.start)
            assertEquals("q520", opened.items[opened.currentIndex].id)
            assertEquals(total - 470, opened.items.size)
            assertTrue(opened.hasEarlier)
            assertFalse(opened.hasLater)

            vm.loadEarlier()
            val whole = vm.shows { it.start == 0 }
            assertEquals((0 until total).map { "q$it" }, whole.items.map { it.id })
            assertEquals("q520", whole.items[whole.currentIndex].id)
        }
    }
}
