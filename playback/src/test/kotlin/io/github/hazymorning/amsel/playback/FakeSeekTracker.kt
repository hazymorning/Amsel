package io.github.hazymorning.amsel.playback

import io.github.hazymorning.amsel.data.CurrentItemStatus
import io.github.hazymorning.amsel.data.ItemPosition
import io.github.hazymorning.amsel.data.SeekTracker
import kotlinx.coroutines.CompletableDeferred

class FakeSeekTracker(var currentItemStatus: CurrentItemStatus? = null) : SeekTracker {
    val calls = mutableListOf<String>()
    var pausedPosition: ItemPosition? = null

    var starting: CompletableDeferred<Unit>? = null
    private var tickets = 0L

    override fun currentItemStatus(queueId: String): CurrentItemStatus? = currentItemStatus

    override fun startSeek(queueId: String, place: ItemPosition): Long {
        pausedPosition = null
        return (++tickets).also { calls += "startSeek $it $queueId ${place.seconds} ${place.uri}" }
    }

    override fun sent(queueId: String, ticket: Long) {
        calls += "sent $ticket"
    }

    override fun answered(queueId: String, ticket: Long) {
        calls += "answered $ticket"
    }

    override fun failed(queueId: String, ticket: Long) {
        calls += "failed $ticket"
    }

    override fun setPausedPosition(queueId: String, place: ItemPosition) {
        calls += "setPausedPosition ${place.seconds}"
        pausedPosition = place
    }

    override fun pausedPosition(queueId: String): ItemPosition? = pausedPosition

    var spokenPlace: ItemPosition? = null

    override fun spokenPlace(queueId: String): ItemPosition? = spokenPlace

    override suspend fun awaitStarted(queueId: String) {
        starting?.await()
    }

    override suspend fun awaitPaused(queueId: String) {
        calls += "awaitPaused $queueId"
    }
}
