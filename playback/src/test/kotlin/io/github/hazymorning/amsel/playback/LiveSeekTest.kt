package io.github.hazymorning.amsel.playback

import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.QueueOption
import io.github.hazymorning.amsel.api.allLibraryItems
import io.github.hazymorning.amsel.api.fakeSpeakers
import io.github.hazymorning.amsel.api.waitFor
import io.github.hazymorning.amsel.api.withLiveApi
import io.github.hazymorning.amsel.data.QueueState
import io.github.hazymorning.amsel.data.SeekTracker
import io.github.hazymorning.amsel.data.SpeakerRepository
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** MA_SEEK_URI names another item to seek in; the default is the library's longest song. */
class LiveSeekTest {
    private class Rig(
        val api: MaApi,
        val speakers: SpeakerRepository,
        val commands: SpeakerCommands,
        val sent: AtomicInteger,
        val kitchen: String,
    ) {
        var length = 0

        fun state(): QueueState? = speakers.queues.value[kitchen]

        fun shown(): Double = state()?.secondsAt(now()) ?: -1.0
    }

    private fun live(block: suspend (Rig) -> Unit) = withLiveApi { api, client ->
        val speakers = SpeakerRepository(api, ::now, this)
        launch { client.events.collect(speakers::onEvent) }
        val sent = AtomicInteger()
        val counted = object : SeekTracker by speakers {
            override fun sent(queueId: String, ticket: Long) {
                sent.incrementAndGet()
                speakers.sent(queueId, ticket)
            }
        }
        val commands = speakerCommands(api, counted, this, elapsedRealtime = ::now)
        val rig = Rig(api, speakers, commands, sent, api.fakeSpeakers().getValue("Kitchen"))
        val uri = System.getenv("MA_SEEK_URI")
            ?: api.allLibraryItems(MediaType.Track, LibrarySort.AToZ).maxBy { it.duration ?: 0 }.uri
        speakers.refresh()
        api.playMedia(rig.kitchen, listOf(uri), QueueOption.Replace)
        waitFor { rig.state()?.takeIf { it.queue.isPlaying && it.queue.currentItem != null } }
        // A book resumes where it was left: every test starts from the item's first seconds.
        api.seek(rig.kitchen, 1)
        delay(1_500)
        rig.length = rig.state()?.queue?.currentItem?.let { it.mediaItem?.duration ?: it.duration } ?: 0
        assertTrue("an item of 15 s or more to seek in, was ${rig.length}", rig.length >= 15)
        try {
            block(rig)
        } finally {
            api.stop(rig.kitchen)
        }
    }

    /**
     * The server briefly reports the old stream's time added to the target; that never shows. See
     * docs/API-NOTES.md, "Position after a seek or a play".
     */
    @Test fun `a seek shows its target at once, stands there, and runs on from it`() = live { rig ->
        delay(3_000)
        val target = (rig.length / 2).coerceAtMost(600)
        val started = now()
        rig.commands.seek(rig.kitchen, target)
        assertEquals(target.toDouble(), rig.shown(), 0.0)
        assertTrue(rig.state()?.seeking == true)
        var stood = 0
        while (now() - started < 3_000) {
            rig.assertNear(target, since = started)
            if (rig.state()?.seeking == true) stood++
            delay(20)
        }
        assertTrue("it stood at the target before it ran on", stood > 0)
        waitFor { rig.state()?.takeIf { !it.seeking } }
        assertEquals(1, rig.sent.get())
        val there = rig.shown()
        delay(1_200)
        assertTrue("it runs on: $there, then ${rig.shown()}", rig.shown() > there + 0.8)
        rig.assertNear(target, since = started)
    }

    @Test fun `taps that follow one another reach the server as one seek`() = live { rig ->
        val taps = (System.getenv("MA_SEEK_TAPS")?.toIntOrNull() ?: 5)
        val gap = (System.getenv("MA_SEEK_GAP_MS")?.toLongOrNull() ?: 150)
        val step = ((rig.length - if (rig.length > 600) 60 else 6) / taps).coerceAtLeast(1)
        var target = 2
        var tapped = now()
        repeat(taps) {
            target += step
            tapped = now()
            rig.commands.seek(rig.kitchen, target, step = true)
            assertEquals(target.toDouble(), rig.shown(), 0.0)
            delay(gap)
        }
        waitFor { rig.state()?.takeIf { !it.seeking && rig.sent.get() > 0 } }
        delay(1_000)
        assertEquals(1, rig.sent.get())
        rig.assertNear(target, since = tapped)
    }

    @Test fun `a paused speaker is sent no seek, stays paused, and plays from where it was put`() = live { rig ->
        rig.commands.pause(rig.kitchen)
        waitFor { rig.state()?.takeIf { !it.queue.isPlaying } }
        val target = (rig.length / 2).coerceAtMost(900)
        rig.commands.seek(rig.kitchen, target - 2)
        rig.commands.seek(rig.kitchen, target, step = true)
        delay(SeekController.SETTLE_MS + 1_500)
        assertEquals(0, rig.sent.get())
        assertFalse(rig.state()?.queue?.isPlaying == true)
        assertEquals(target.toDouble(), rig.shown(), 0.0)
        val played = now()
        rig.commands.play(rig.kitchen)
        assertEquals(1, rig.sent.get())
        waitFor { rig.state()?.takeIf { it.queue.isPlaying && !it.seeking } }
        rig.assertNear(target, since = played)
    }

    @Test fun `a seek and a pause right after it end paused at the place sought`() = live { rig ->
        val target = (rig.length / 2).coerceAtMost(1_200)
        val started = now()
        rig.commands.seek(rig.kitchen, target)
        rig.commands.pause(rig.kitchen)
        waitFor { rig.state()?.takeIf { !it.queue.isPlaying && !it.seeking } }
        delay(1_500)
        assertFalse(rig.state()?.queue?.isPlaying == true)
        rig.assertNear(target, since = started)
    }

    /** The server overruns a pause sent while it starts a play (docs/API-NOTES.md, "A pause or a stop"). */
    @Test fun `a pause while the speaker starts to play again ends paused`() = live { rig ->
        rig.commands.pause(rig.kitchen)
        waitFor { rig.state()?.takeIf { !it.queue.isPlaying } }
        delay(1_000)
        coroutineScope {
            launch { rig.commands.play(rig.kitchen) }
            delay(150)
            rig.commands.pause(rig.kitchen)
        }
        delay(4_000)
        assertFalse("it plays on", rig.state()?.queue?.isPlaying == true)
    }

    @Test fun `a pause while a stopped speaker starts an item ends paused`() = live { rig ->
        val uri = checkNotNull(rig.state()?.queue?.currentItem?.mediaItem?.uri)
        rig.api.stop(rig.kitchen)
        waitFor { rig.state()?.takeIf { !it.queue.isPlaying } }
        delay(1_500)
        rig.commands.playMedia(PlayRequest(rig.kitchen, listOf(uri)))
        delay(150)
        rig.commands.pause(rig.kitchen)
        delay(4_000)
        assertFalse("it plays on", rig.state()?.queue?.isPlaying == true)
    }

    private fun Rig.assertNear(target: Int, since: Long) {
        val shown = shown()
        val passed = (now() - since) / 1000.0
        assertTrue(
            "shown $shown, ${passed}s after a seek to $target",
            shown >= target && shown <= target + passed + 0.5,
        )
    }

    private companion object {
        fun now(): Long = System.nanoTime() / 1_000_000
    }
}
