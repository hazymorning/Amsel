package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MaEvent
import io.github.hazymorning.amsel.api.PlayProgress
import io.github.hazymorning.amsel.api.PlayerQueue
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Whose listening each queue's item counts for (docs/API-NOTES.md, "Queue owner"). From Schema.ITEM_OWNER the
 * item names its user; before, only the server's played reports do, every 30 s while it plays and at each pause.
 */
class QueueOwnerTracker(private val events: Flow<MaEvent>, private val scope: CoroutineScope) {
    private val reported = ConcurrentHashMap<String, ItemOwner>()

    fun start() {
        scope.launch {
            events.collect { event ->
                if (event.name != "media_item_played") return@collect
                val played = event.decode(PlayProgress.serializer()) ?: return@collect
                val queueId = played.playerId ?: return@collect
                reported[queueId] = ItemOwner(played.uri, played.userId ?: return@collect)
            }
        }
    }

    /** Null until the server says. */
    fun ownerOf(queue: PlayerQueue): String? {
        val item = queue.currentItem ?: return null
        item.userId?.let { return it }
        return reported[queue.queueId]?.takeIf { it.uri == item.mediaItem?.uri }?.userId
    }

    private data class ItemOwner(val uri: String, val userId: String)
}
