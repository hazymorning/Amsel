package io.github.hazymorning.amsel.ui.screens.library

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.saveable.Saver

@Stable
internal sealed interface KindScrollState {
    val state: ScrollableState
    val index: Int
    val offset: Int
    val visibleItems: Int
    val totalItems: Int

    val progress: Float get() = index.toFloat() / (totalItems - visibleItems).coerceAtLeast(1)

    fun requestScrollTo(index: Int, offset: Int)

    suspend fun scrollTo(index: Int)

    class Rows(override val state: LazyListState) : KindScrollState {
        override val index get() = state.firstVisibleItemIndex
        override val offset get() = state.firstVisibleItemScrollOffset
        override val visibleItems get() = state.layoutInfo.visibleItemsInfo.size
        override val totalItems get() = state.layoutInfo.totalItemsCount

        override fun requestScrollTo(index: Int, offset: Int) = state.requestScrollToItem(index, offset)

        override suspend fun scrollTo(index: Int) = state.scrollToItem(index)
    }

    class Covers(override val state: LazyGridState) : KindScrollState {
        override val index get() = state.firstVisibleItemIndex
        override val offset get() = state.firstVisibleItemScrollOffset
        override val visibleItems get() = state.layoutInfo.visibleItemsInfo.size
        override val totalItems get() = state.layoutInfo.totalItemsCount

        override fun requestScrollTo(index: Int, offset: Int) = state.requestScrollToItem(index, offset)

        override suspend fun scrollTo(index: Int) = state.scrollToItem(index)
    }
}

@Stable
internal class LibraryScrollPositions(private val saved: Map<String, List<Int>> = emptyMap()) {
    private val states = mutableMapOf<LibraryKind, KindScrollState>()

    operator fun get(kind: LibraryKind): KindScrollState = states.getOrPut(kind) {
        val (index, offset) = saved[kind.name] ?: listOf(0, 0)
        if (kind.covers) {
            KindScrollState.Covers(LazyGridState(index, offset))
        } else {
            KindScrollState.Rows(LazyListState(index, offset))
        }
    }

    fun handOver(from: LibraryKind, to: LibraryKind) {
        val left = get(from)
        if (left.index == 0) get(to).requestScrollTo(0, left.offset) else get(to).requestScrollTo(1, 0)
    }

    companion object {
        val Saver: Saver<LibraryScrollPositions, HashMap<String, List<Int>>> = Saver(
            save = { positions ->
                val now = positions.states.map { (kind, state) -> kind.name to arrayListOf(state.index, state.offset) }
                HashMap(positions.saved + now)
            },
            restore = { LibraryScrollPositions(it) },
        )
    }
}
