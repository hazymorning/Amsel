package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.data.ItemPosition
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.positionAt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/**
 * Where the book or episode that plays is, again every [everyMs] while it plays; null while none plays or while
 * [yours] does not know it as this user's. The server saves a place only when playback stops, so Continue listening
 * shows this one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<NowPlayingUi?>.listeningPlaces(
    now: () -> Long,
    yours: (NowPlayingUi) -> Boolean,
    everyMs: Long = PLACE_EVERY_MS,
): Flow<ItemPosition?> = map { shown -> shown?.takeIf { it.spoken && it.runs && it.key != null } }
    .distinctUntilChanged { a, b ->
        a?.key == b?.key && a?.positionMs == b?.positionMs && a?.positionAtMs == b?.positionAtMs &&
            a?.speed == b?.speed
    }
    .transformLatest { shown ->
        val uri = shown?.key ?: return@transformLatest emit(null)
        // Asked each time: before Schema.ITEM_OWNER only the server's reports, every 30 s, name the listener.
        while (true) {
            emit(ItemPosition(uri, shown.positionAt(now()) / MS_PER_SECOND).takeIf { yours(shown) })
            delay(everyMs)
        }
    }

private const val PLACE_EVERY_MS = 15_000L

private const val MS_PER_SECOND = 1000.0
