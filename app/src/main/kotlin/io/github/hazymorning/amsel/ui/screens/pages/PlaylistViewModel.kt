package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.PlaylistEdit
import io.github.hazymorning.amsel.app.retryWhileOpen
import io.github.hazymorning.amsel.data.CachedPage
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.TrackUi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaylistViewModel(
    private val key: String,
    private val source: PageSource,
    private val mapper: UiMapper,
    playing: Flow<String?>,
    edits: Flow<PlaylistEdit>,
    private val messages: MessageController,
    private val background: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val page = MutableStateFlow(PlaylistUiState(loading = true))
    private val covers = MutableStateFlow<ArtRef?>(null)
    private val loader = PageLoader(viewModelScope, source) { load() }
    private val retryLoad = retryWhileOpen(messages, ::retry)

    val state: StateFlow<PlaylistUiState> = combine(page, source.row(key), playing, covers) { page, row, uri, covers ->
        shown(page, row, covers).copy(currentTrackKey = uri)
    }.stateIn(viewModelScope, WhileShown, page.value)

    init {
        viewModelScope.launch {
            edits.collect { edit ->
                when (edit) {
                    is PlaylistEdit.Removed -> page.update { it.without(edit.position) }

                    is PlaylistEdit.Added -> loader.load()

                    // The trimmed rows no longer match the server: cleared and reloaded.
                    is PlaylistEdit.Failed -> {
                        page.update { it.copy(rows = emptyList()) }
                        loader.load()
                    }
                }
            }
        }
        loader.load()
    }

    fun retry() = loader.load()

    // The index row gives the header until the server answers. A playlist without a picture wears the row's covers,
    // else the [covers].
    private fun shown(page: PlaylistUiState, row: LibraryItemEntity?, covers: ArtRef?): PlaylistUiState {
        val playlist = page.playlist ?: row?.let(mapper::playlistHeader) ?: return page
        val media = mapper.following(row, playlist.media)
        return page.copy(playlist = playlist.copy(media = media.copy(art = media.art ?: covers)))
    }

    private suspend fun PageLoad.load() {
        page.update { it.copy(loading = true, unavailable = false) }
        val item = ask { source.item(key) }
        val songs = ask { source.playlistTracks(key, 0, FIRST_ROWS) }
        if (first) source.shown(key)?.let { last -> showAgain(last) }
        val playlist = item.await()
        if (playlist != null) page.update { it.copy(playlist = mapper.playlistHeader(playlist)) }
        val served = songs.await()
        if (served != null) covers.value = mapper.pageCovers(emptyList(), served.items)
        if (playlist != null && served != null) launch { source.keep(key, CachedPage(playlist, served.items)) }
        val rows = served?.let { rows(it.items, offset = 0) }
        page.update {
            it.copy(
                rows = rows?.counted() ?: it.rows,
                complete = served?.complete == true,
                loading = false,
                unavailable = playlist == null || served == null,
            )
        }
        var next = served?.takeUnless { it.complete }?.next
        while (next != null) next = loadMore(next)
        messages.loadFailed(failure, shown(page.value, source.row(key).first(), null).showUnavailable, retryLoad)
    }

    /** Where the next songs start, or null after the last ones or a failure. */
    private suspend fun PageLoad.loadMore(offset: Int): Int? {
        val served = ask { source.playlistTracks(key, offset, MaApi.PAGE) }.await()
        if (served == null) {
            page.update { it.copy(unavailable = true) }
            return null
        }
        val rows = rows(served.items, offset)
        page.update { it.copy(rows = (it.rows + rows).counted(), complete = served.complete) }
        return served.next.takeUnless { served.complete }
    }

    // Not complete, so no removal uses a position that may have moved since.
    private suspend fun showAgain(last: CachedPage) {
        val rows = rows(last.rows, offset = 0)
        covers.value = mapper.pageCovers(emptyList(), last.rows)
        page.update { it.copy(playlist = it.playlist ?: mapper.playlistHeader(last.item), rows = rows.counted()) }
    }

    private suspend fun rows(items: List<MediaItem>, offset: Int): List<PlaylistRow> = withContext(background) {
        items.mapIndexed { i, item ->
            PlaylistRow(mapper.track(item), position = item.position?.toInt() ?: (offset + i + 1))
        }
    }
}

internal const val FIRST_ROWS = 50

@Immutable
data class PlaylistUi(
    val media: MediaUi,
    /** The server's is_editable: false for the built-in playlists. */
    val editable: Boolean = false,
)

/** [position] is 1-based, as the server numbers a playlist's tracks. [nth]: a playlist can hold a track again. */
@Immutable
data class PlaylistRow(val track: TrackUi, val position: Int, val nth: Int = 1) {
    /** Unique in the list, and the same after another row's removal. */
    val key: String get() = "${track.key}#$nth"
}

internal fun List<PlaylistRow>.counted(): List<PlaylistRow> {
    val counts = HashMap<String, Int>()
    return map { row ->
        val nth = (counts[row.track.key] ?: 0) + 1
        counts[row.track.key] = nth
        row.copy(nth = nth)
    }
}

@Immutable
data class PlaylistUiState(
    val playlist: PlaylistUi? = null,
    val rows: List<PlaylistRow> = emptyList(),
    val currentTrackKey: String? = null,
    val loading: Boolean = false,
    val complete: Boolean = false,
    val unavailable: Boolean = false,
) {
    val showUnavailable: Boolean = unavailable && (playlist == null || rows.isEmpty())

    val tracksLoading: Boolean = rows.isEmpty() && (loading || playlist == null)

    val isEmpty: Boolean = playlist != null && rows.isEmpty() && !loading && !unavailable

    val durationSec: Int = rows.sumOf { it.track.durationSec }

    /** Later positions move up by one, as the server's do. */
    fun without(position: Int): PlaylistUiState {
        val removed = rows.find { it.position == position } ?: return this
        val left = (rows - removed).map { if (it.position > position) it.copy(position = it.position - 1) else it }
        return copy(rows = left.counted())
    }
}
