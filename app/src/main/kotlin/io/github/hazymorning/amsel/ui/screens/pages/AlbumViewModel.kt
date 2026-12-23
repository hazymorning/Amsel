package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.retryWhileOpen
import io.github.hazymorning.amsel.data.CachedPage
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.TrackUi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AlbumViewModel(
    private val key: String,
    private val source: PageSource,
    private val mapper: UiMapper,
    playing: Flow<String?>,
    private val messages: MessageController,
) : ViewModel() {
    private val page = MutableStateFlow(AlbumUiState(loading = true))
    private val loader = PageLoader(viewModelScope, source) { load() }
    private val retryLoad = retryWhileOpen(messages, ::retry)

    val state: StateFlow<AlbumUiState> = combine(page, source.row(key), playing) { page, row, uri ->
        shown(page, row).copy(currentTrackKey = uri)
    }.stateIn(viewModelScope, WhileShown, page.value)

    init {
        loader.load()
    }

    fun retry() = loader.load()

    // The index row gives the header until the server answers.
    private fun shown(page: AlbumUiState, row: LibraryItemEntity?): AlbumUiState {
        val album = page.album ?: row?.let(mapper::albumHeader) ?: return page
        return page.copy(album = album.copy(media = mapper.following(row, album.media)))
    }

    private suspend fun PageLoad.load() {
        page.update { it.copy(loading = true, unavailable = false) }
        val item = ask { source.item(key) }
        val songs = ask { source.albumTracks(key) }
        launch {
            val artist = page.value.album?.media?.artistKey ?: source.row(key).first()?.artistUri
            moreByArtist(artist ?: item.await()?.artistUri)
        }
        if (first) source.shown(key)?.let { last -> page.update { it.from(last) } }
        val album = item.await()
        if (album != null) page.update { it.copy(album = mapper.albumHeader(album)) }
        val tracks = songs.await()
        page.update {
            it.copy(
                tracks = tracks?.map(mapper::track) ?: it.tracks,
                loading = false,
                unavailable = album == null || tracks == null,
            )
        }
        messages.loadFailed(failure, shown(page.value, source.row(key).first()).showUnavailable, retryLoad)
        if (album != null && tracks != null) source.keep(key, CachedPage(album, tracks))
    }

    private fun AlbumUiState.from(last: CachedPage) = copy(
        album = album ?: mapper.albumHeader(last.item),
        tracks = tracks.ifEmpty { last.rows.map(mapper::track) },
    )

    private suspend fun moreByArtist(artistKey: String?) {
        if (artistKey == null) return
        val albums = orNullOnFailure { source.artistAlbums(artistKey) } ?: return
        val shown = mapper.covered(mapper.newestFirst(albums, except = key), source)
        page.update { it.copy(moreByArtist = shown) }
    }
}

@Immutable
data class AlbumUi(
    val media: MediaUi,
    val year: Int? = null,
    /** Its tracks are by different artists, though the server names one ("Various Artists"). */
    val compilation: Boolean = false,
)

@Immutable
data class AlbumUiState(
    val album: AlbumUi? = null,
    val tracks: List<TrackUi> = emptyList(),
    val moreByArtist: List<MediaUi> = emptyList(),
    val currentTrackKey: String? = null,
    val loading: Boolean = false,
    val unavailable: Boolean = false,
) {
    val showUnavailable: Boolean = unavailable && (album == null || tracks.isEmpty())

    val tracksLoading: Boolean = tracks.isEmpty() && (loading || album == null)

    val durationSec: Int = tracks.sumOf { it.durationSec }

    // The track's artist only where it differs from the album's: guests and a compilation's artists
    // show, and the album artist is not repeated on every row.
    fun subtitleOf(track: TrackUi): String? = track.artist.takeIf { it != album?.media?.subtitle }
}
