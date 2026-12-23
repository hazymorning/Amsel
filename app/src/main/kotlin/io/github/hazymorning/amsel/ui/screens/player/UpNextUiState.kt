package io.github.hazymorning.amsel.ui.screens.player

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.api.PlayerQueue
import io.github.hazymorning.amsel.ui.components.moved
import io.github.hazymorning.amsel.ui.model.QueueItemUi

@Immutable
data class UpNextUiState(
    val items: List<QueueItemUi> = emptyList(),
    val start: Int = 0,
    val total: Int = 0,
    val loading: Boolean = false,
    @StringRes val failure: Int? = null,
    /** The first row that may move or go: the server keeps what the speaker already holds. */
    val firstEditable: Int = 0,
) {
    val isEmpty: Boolean get() = !loading && failure == null && items.isEmpty()

    val hasEarlier: Boolean get() = start > 0

    val hasLater: Boolean get() = start + items.size < total

    val currentIndex: Int get() = items.indexOfFirst { it.isCurrent }.coerceAtLeast(0)

    internal fun following(queue: PlayerQueue?, tapped: String?): UpNextUiState {
        val current = tapped ?: queue?.currentItem?.queueItemId
        val held = listOfNotNull(queue?.currentIndex, queue?.indexInBuffer).maxOrNull() ?: -1
        return copy(
            items = items.map { it.copy(isCurrent = it.id == current) },
            firstEditable = (held + 1 - start).coerceAtLeast(0),
            total = queue?.items ?: (start + items.size),
        )
    }

    internal fun withRow(row: QueueItemUi, index: Int): UpNextUiState {
        if (items.any { it.id == row.id }) return this
        return copy(items = items.toMutableList().apply { add(index.coerceAtMost(size), row) })
    }

    internal fun withRowAt(id: String, index: Int): UpNextUiState {
        val at = items.indexOfFirst { it.id == id }
        return if (at < 0) this else copy(items = items.moved(at, index.coerceAtMost(items.lastIndex)))
    }
}
