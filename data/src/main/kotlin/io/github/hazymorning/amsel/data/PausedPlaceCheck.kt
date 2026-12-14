package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.MaEvent
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.PlayProgress
import io.github.hazymorning.amsel.api.PlayerQueue
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Up to 2.11.0b7 a pause or a stop soon after a seek, the server's sleep timer's too, is saved at the seek's
 * target plus the time the replaced stream had run, minutes or hours ahead and even finished, while the queue
 * itself rests at the right place (docs/API-NOTES.md, "A pause after a seek"): that place is saved over it.
 */
class PausedPlaceCheck(
    private val events: Flow<MaEvent>,
    private val userId: () -> String?,
    /** Where the book or episode on a queue rests by the server's own report; null while it plays. */
    private val restingPlace: (queueId: String) -> ItemPosition?,
    private val scope: CoroutineScope,
    private val save: suspend (item: ItemUri, name: String, seconds: Int, queueId: String) -> Unit,
) {
    private val pending = ConcurrentHashMap<String, Job>()

    fun start() {
        scope.launch {
            events.collect { event ->
                val played = event.pauseReport() ?: return@collect
                val job = scope.launch { check(played) }
                pending.put(played.uri, job)?.cancel()
                job.invokeOnCompletion { pending.remove(played.uri, job) }
            }
        }
    }

    /** A mark made here is newer than the report, and a save after it would undo it. */
    fun forget(uri: String) {
        pending.remove(uri)?.cancel()
    }

    private suspend fun check(played: PlayProgress) {
        val queueId = played.playerId ?: return
        val reported = played.secondsPlayed ?: return
        // Audiobookshelf drops a second write of an item within 8 s of the first.
        delay(AUDIOBOOKSHELF_WAIT_MS)
        val place = restingPlace(queueId)?.takeIf { it.uri == played.uri } ?: return
        val item = ItemUri.parse(played.uri) ?: return
        if (place.seconds < 1 || reported - place.seconds <= TOLERANCE_S) return
        try {
            save(item, played.name, place.seconds.toInt(), queueId)
        } catch (e: MaException) {
            // Without library.write or a connection the server's report stands.
        } catch (e: IOException) {
            // As above.
        }
    }

    private fun MaEvent.pauseReport(): PlayProgress? {
        if (name != "media_item_played") return null
        val played = decode(PlayProgress.serializer()) ?: return null
        // The save counts for this phone's user, so a report that names no one is left alone.
        return played.takeIf { !it.isPlaying && it.userId != null && it.userId == userId() }
    }

    private companion object {
        const val AUDIOBOOKSHELF_WAIT_MS = 9_000L
        const val TOLERANCE_S = 3.0
    }
}

/** Where the book or episode on the queue rests, paused or stopped, by the server's own report; null while it plays. */
internal fun PlayerQueue.restingPlace(): ItemPosition? {
    if (isPlaying || playActionInProgress) return null
    val uri = currentItem?.mediaItem?.takeIf { it.isSpokenWord }?.uri ?: return null
    return ItemPosition(uri, elapsedTime)
}
