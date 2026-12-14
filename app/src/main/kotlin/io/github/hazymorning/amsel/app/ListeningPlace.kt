package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.positionAt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

data class ListeningPlace(val uri: String, val positionMs: Long)

/**
 * Where the book or episode that plays is, again every [everyMs] while it plays; null while none plays. The server
 * saves a place only when playback stops, so Continue listening shows this one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<NowPlayingUi?>.listeningPlaces(now: () -> Long, everyMs: Long = PLACE_EVERY_MS): Flow<ListeningPlace?> =
    map { shown -> shown?.takeIf { it.spoken && it.runs && it.key != null } }
        .distinctUntilChanged { a, b ->
            a?.key == b?.key && a?.positionMs == b?.positionMs && a?.positionAtMs == b?.positionAtMs &&
                a?.speed == b?.speed
        }
        .transformLatest { shown ->
            val uri = shown?.key ?: return@transformLatest emit(null)
            while (true) {
                emit(ListeningPlace(uri, shown.positionAt(now())))
                delay(everyMs)
            }
        }

private const val PLACE_EVERY_MS = 15_000L
