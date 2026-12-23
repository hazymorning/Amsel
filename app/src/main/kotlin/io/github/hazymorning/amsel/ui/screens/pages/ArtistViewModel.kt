package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.retryWhileOpen
import io.github.hazymorning.amsel.data.CachedPage
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.mapping.albumBesides
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.TrackUi
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

class ArtistViewModel(
    private val key: String,
    private val source: PageSource,
    private val mapper: UiMapper,
    playing: Flow<String?>,
    private val messages: MessageController,
    private val similarOffered: Flow<Boolean>,
) : ViewModel() {
    private val page = MutableStateFlow(ArtistUiState(loading = true, popularLoading = true))
    private val covers = MutableStateFlow<ArtRef?>(null)
    private val loader = PageLoader(viewModelScope, source) { load() }
    private val retryLoad = retryWhileOpen(messages, ::retry)

    val state: StateFlow<ArtistUiState> = combine(page, source.row(key), playing, covers) { page, row, uri, covers ->
        shown(page, row, covers).copy(currentTrackKey = uri)
    }.stateIn(viewModelScope, WhileShown, page.value)

    init {
        loader.load()
    }

    fun retry() = loader.load()

    // The index row gives the header until the server answers. An artist without a picture gets the [covers].
    private fun shown(page: ArtistUiState, row: LibraryItemEntity?, covers: ArtRef?): ArtistUiState {
        val artist = mapper.following(row, page.artist ?: row?.let(mapper::media) ?: return page)
        return page.copy(artist = artist.copy(art = artist.art ?: covers))
    }

    private suspend fun PageLoad.load() {
        page.update { it.copy(loading = true, popularLoading = true, unavailable = false) }
        val item = ask { source.item(key) }
        val popular = ask { source.artistTopTracks(key) }
        val albums = ask { source.artistAlbums(key) }
        launch { similarArtists(item) }
        if (first) source.shown(key)?.let { last -> showAgain(last) }
        val albumsFromIndex = showIndexedAlbums()
        // Each part shows as it answers, as popular songs are the slow call; the page is unavailable only once all
        // have answered.
        val songsShown = launch {
            val list = popular.await()
            page.update {
                it.copy(
                    artist = it.artist ?: list?.let(::namedIn),
                    popular = list?.map(mapper::track) ?: it.popular,
                    popularLoading = false,
                )
            }
        }
        val albumsShown = launch {
            val list = albums.await() ?: return@launch
            val shown = mapper.covered(mapper.newestFirst(list), source)
            page.update { it.copy(artist = it.artist ?: namedIn(list), albums = shown) }
        }
        val served = item.await()
        if (served != null) page.update { it.copy(artist = mapper.media(served)) }
        joinAll(songsShown, albumsShown)
        val servedPopular = popular.await()
        val servedAlbums = albums.await()
        if (servedAlbums != null || servedPopular != null) {
            covers.value = mapper.pageCovers(servedAlbums.orEmpty(), servedPopular.orEmpty())
        }
        page.update {
            // An artist a music service is slow to describe still gets a page, named by its albums and songs.
            val unavailable = it.artist == null || (servedPopular == null && servedAlbums == null)
            it.copy(
                loading = false,
                unavailable = unavailable,
                // Index albums are dropped for an artist the server cannot give; albums an earlier visit got from the
                // server stay.
                albums = if (unavailable && servedAlbums == null && albumsFromIndex) emptyList() else it.albums,
            )
        }
        messages.loadFailed(failure, shown(page.value, source.row(key).first(), null).showUnavailable, retryLoad)
        if (served != null && servedPopular != null && servedAlbums != null) {
            source.keep(key, CachedPage(served, servedPopular, servedAlbums))
        }
    }

    private fun namedIn(lists: List<MediaItem>): MediaUi? {
        val named = lists.firstNotNullOfOrNull { item -> item.artists.firstOrNull { it.uri == key } } ?: return null
        return MediaUi(key, MediaKind.Artist, named.name, art = mapper.art(named.cover))
    }

    private suspend fun showAgain(last: CachedPage) {
        covers.value = mapper.pageCovers(last.shelf, last.rows)
        val shelf = mapper.covered(mapper.newestFirst(last.shelf), source)
        page.update {
            it.copy(
                artist = it.artist ?: mapper.media(last.item),
                popular = it.popular.ifEmpty { last.rows.map(mapper::track) },
                albums = it.albums.ifEmpty { shelf },
            )
        }
    }

    private suspend fun showIndexedAlbums(): Boolean {
        if (page.value.albums.isNotEmpty()) return false
        val rows = source.cachedAlbums(key)
        if (rows.isEmpty()) return false
        page.update { it.copy(albums = it.albums.ifEmpty { mapper.newestFirstRows(rows) }) }
        return true
    }

    // Waits until the server offers similar artists, which right after a connect is not known yet.
    private suspend fun similarArtists(artist: Deferred<MediaItem?>) {
        if (similarOffered.firstOrNull { it } != true) return
        val found = orNullOnFailure { source.similarArtists(key) } ?: return
        val shown = mapper.covered(found.similarTo(key, artist.await()).map(mapper::media), source)
        page.update { it.copy(similar = shown) }
    }
}

@Immutable
data class ArtistUiState(
    val artist: MediaUi? = null,
    val popular: List<TrackUi> = emptyList(),
    val albums: List<MediaUi> = emptyList(),
    val similar: List<MediaUi> = emptyList(),
    val currentTrackKey: String? = null,
    val loading: Boolean = false,
    val popularLoading: Boolean = false,
    val unavailable: Boolean = false,
) {
    val showUnavailable: Boolean = unavailable && (artist == null || (popular.isEmpty() && albums.isEmpty()))

    val contentLoading: Boolean = popular.isEmpty() && albums.isEmpty() && (loading || artist == null)

    val popularPending: Boolean = popularLoading && popular.isEmpty() && !contentLoading

    // For a single, its artists unless they are just this artist, which would say nothing on its own page.
    fun subtitleOf(track: TrackUi): String? = albumBesides(track.title, track.album)
        ?: track.artist.takeUnless { it.equals(artist?.title, ignoreCase = true) }
}
