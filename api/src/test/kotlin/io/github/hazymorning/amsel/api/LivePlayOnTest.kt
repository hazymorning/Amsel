package io.github.hazymorning.amsel.api

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class LivePlayOnTest {
    // Before schema 127 a transfer left the target counting for whoever played there last.
    @Test fun `music moved to a speaker someone else used last counts for who moved it`() = withLiveApi { api, _ ->
        val speakers = api.fakeSpeakers()
        val kitchen = speakers.getValue("Kitchen")
        val living = speakers.getValue("Living Room")
        val album = api.libraryItems(MediaType.Album).first { it.name == "Second Wind" }
        // The album's longest song, 20 s: long enough to be reported on both speakers.
        val song = api.albumTracks(album.itemId, album.provider).maxBy { it.duration ?: 0 }.uri
        asOtherUser(api) { other ->
            other.playMedia(living, listOf(song), QueueOption.Replace)
            waitFor { api.queue(living)?.takeIf { it.isPlaying } }
            other.pause(living)
        }
        val me = waitFor { api.client.state.value.let { it as? ConnectionState.Connected }?.user }

        api.playMedia(kitchen, listOf(song), QueueOption.Replace)
        // The server reports nothing for an item played less than 5 s.
        waitFor { api.queue(kitchen)?.takeIf { it.isPlaying && it.elapsedTime >= 6 } }
        api.transfer(kitchen, living, play = true, current = song)
        waitFor { api.queue(living)?.takeIf { it.isPlaying } }
        // The report of Kitchen's stop counts for its own listener: it has to be over first.
        delay(1_500)
        val report = coroutineScope {
            val paused = async(start = CoroutineStart.UNDISPATCHED) {
                api.client.events.first { event ->
                    event.name == "media_item_played" &&
                        event.decode(PlayProgress.serializer())?.let { it.uri == song && !it.isPlaying } == true
                }
            }
            api.pause(living)
            withTimeout(20_000) { paused.await() }
        }
        assertEquals(me.userId, report.decode(PlayProgress.serializer())?.userId)
    }

    private suspend fun asOtherUser(admin: MaApi, block: suspend (MaApi) -> Unit) {
        // An earlier run may have made the account.
        orNullOnFailure {
            admin.client.call(
                "auth/user/create",
                buildJsonObject {
                    put("username", "ben")
                    put("password", "ben-live-pw")
                    put("role", "user")
                    put("display_name", "Ben")
                },
            )
        }
        signedIn("ben", "ben-live-pw") { api, _ -> block(api) }
    }
}
