package io.github.hazymorning.amsel.api

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

/** Needs scripts/test-server/live.sh; skipped unless MA_URL is set. */
class PlayOnLiveServerTest {
    // Before schema 127 a transfer left the target counting for whoever played there last.
    @Test fun `music moved to a speaker someone else used last counts for the one who moved it`() = live { api, info ->
        val speakers = waitForSpeakers(api)
        val kitchen = speakers.first { it.shownName == "Kitchen" }.playerId
        val living = speakers.first { it.shownName == "Living Room" }.playerId
        val album = api.libraryItems(MediaType.Album).first { it.name == "Second Wind" }
        // The album's longest song, 20 s: long enough to be reported on both speakers.
        val song = api.albumTracks(album.itemId, album.provider).maxBy { it.duration ?: 0 }.uri
        asOtherUser(api, info) { other ->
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
}
