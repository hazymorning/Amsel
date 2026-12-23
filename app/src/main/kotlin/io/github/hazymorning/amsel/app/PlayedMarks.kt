package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.api.savePlace
import io.github.hazymorning.amsel.api.setPlayed
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.library.ProgressUpdate
import io.github.hazymorning.amsel.data.wholeSeconds
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Marks a book or an episode as played or not. */
internal class PlayedMarks(
    private val data: DataGraph,
    private val messages: MessageController,
    private val scope: CoroutineScope,
) {
    private val api = data.session.api
    private val again = ConcurrentHashMap<String, Job>()

    init {
        scope.launch {
            data.session.state.collect { state ->
                // A waiting mark belongs to the signed-out user and server.
                if (state == SessionState.NeedsSetup) again.values.forEach(Job::cancel)
            }
        }
    }

    fun set(media: MediaUi, played: Boolean): Unit = send {
        val uri = media.key
        val item = ItemUri.parse(uri) ?: return@send
        data.pausedPlaces.forget(uri)
        // Now Playing leaves out a place that is another user's, as on a speaker playing their book.
        val placeMs = media.resumeMs ?: data.library.get(uri)?.resumeMs ?: 0
        val undo = data.library.setPlayedLocally(uri, played, ProgressUpdate(uri, media.fullyPlayed, placeMs))
        try {
            api.setPlayed(item, media.title, played)
        } catch (e: MaException) {
            undo()
            throw e
        }
        writeAgain(uri, retry = { set(media, played) }) { api.setPlayed(item, media.title, played) }
        val seconds = placeMs.wholeSeconds()
        if (!played || media.fullyPlayed || seconds == 0) return@send
        val done =
            if (media.kind == MediaKind.Episode) R.string.player_marked_played else R.string.player_marked_finished
        // Undo puts the place back: mark_unplayed would delete it.
        messages.showUndo(done) { putBack(media, seconds, undo) }
    }

    private fun putBack(media: MediaUi, seconds: Int, undo: suspend () -> Unit): Unit = send {
        val item = ItemUri.parse(media.key) ?: return@send
        data.pausedPlaces.forget(media.key)
        undo()
        api.savePlace(item, media.title, seconds)
        writeAgain(media.key, retry = { putBack(media, seconds, undo) }) { api.savePlace(item, media.title, seconds) }
    }

    private fun send(change: suspend () -> Unit) {
        scope.launch {
            failureOf { change() }?.let { messages.show(failureText(it), retry = { send(change) }) }
        }
    }

    /**
     * The Audiobookshelf provider drops a write within 8 s of its last one and its next sync undoes it, so the write
     * goes again past that guard.
     */
    private fun writeAgain(uri: String, retry: () -> Unit, write: suspend () -> Unit) {
        val job = scope.launch {
            delay(AGAIN_MS)
            failureOf { write() }?.let { messages.show(failureText(it), retry = retry) }
        }
        again.put(uri, job)?.cancel()
        job.invokeOnCompletion { again.remove(uri, job) }
    }

    private companion object {
        const val AGAIN_MS = 9_000L
    }
}
