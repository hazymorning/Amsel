package io.github.hazymorning.amsel.ui.screens.search

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.MaConnectionException
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.SearchResults
import io.github.hazymorning.amsel.api.search
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.FoundItem
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.TrackUi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The library index adds matches a typo kept the server from finding, and answers alone while the server is
 * unreachable.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SearchViewModel(
    private val handle: SavedStateHandle,
    private val search: suspend (String) -> SearchResults,
    private val mapper: UiMapper,
    playing: Flow<String?>,
    library: Flow<List<MediaUi>>,
    private val background: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    /**
     * Built only while collected: a playing book rewrites the index every 30 s, which a Search left behind must not
     * process.
     */
    private val index: StateFlow<SearchIndex?> =
        library.conflate()
            .runningFold<List<MediaUi>, SearchIndex?>(null) { last, items -> SearchIndex.of(items, last) }
            .flowOn(background)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), null)
    private val query = handle.getStateFlow(QUERY, "")
    private val retries = MutableSharedFlow<String>(extraBufferCapacity = 1)

    private val progress = MutableStateFlow(SearchProgress())

    val state: StateFlow<SearchUiState> =
        combine(query, progress, playing, index) { q, p, uri, _ -> p.toUiState(q).copy(playingKey = uri) }
            .stateIn(viewModelScope, WhileShown, progress.value.toUiState(query.value))

    init {
        viewModelScope.launch {
            val typed = query.debounce { if (it.isBlank()) 0L else DEBOUNCE_MS }
                .map { it.trim() }
                .distinctUntilChanged()
            merge(typed, retries).collectLatest { q ->
                if (q.isNotEmpty()) progress.update { it.copy(running = true) }
                progress.value = if (q.isEmpty()) SearchProgress() else answer(q)
            }
        }
    }

    fun onQueryChange(text: String) {
        handle[QUERY] = text
    }

    fun retry() {
        retries.tryEmit(query.value.trim())
    }

    private suspend fun answer(q: String): SearchProgress = coroutineScope {
        val library = async {
            val ready = index.filterNotNull().first()
            ready to withContext(background) { ready.near(FuzzyMatcher.words(q), NEAR_MATCHES) }
        }
        try {
            val raw = search(q)
            val (ready, near) = library.await()
            SearchProgress(q, searchResults(q, raw, mapper, ready.covers).withNear(near))
        } catch (e: MaConnectionException) {
            val results = SearchResultsUi(q).withNear(library.await().second).takeUnless { it.isEmpty }
            SearchProgress(q, results, failureText(e).takeIf { results == null })
        } catch (e: MaCommandException) {
            library.cancel()
            SearchProgress(q, failure = R.string.search_failed)
        }
    }

    private companion object {
        const val QUERY = "query"
        const val DEBOUNCE_MS = 300L
        const val NEAR_MATCHES = 12
    }
}

/** The last answer, [answered] naming its query; it stays in place while the next search is [running]. */
private data class SearchProgress(
    val answered: String? = null,
    val results: SearchResultsUi? = null,
    @StringRes val failure: Int? = null,
    val running: Boolean = false,
) {
    fun toUiState(query: String) = SearchUiState(
        query = query,
        searching = query.isNotBlank() && (running || answered != query.trim()),
        results = results,
        failure = failure,
    )
}

internal fun searchResults(
    query: String,
    raw: SearchResults,
    mapper: UiMapper,
    held: Map<String, ArtRef>,
): SearchResultsUi {
    val exact = sequenceOf(raw.artists, raw.albums, raw.playlists, raw.radio, raw.audiobooks, raw.podcasts, raw.tracks)
        .flatten()
        .firstOrNull { it.name.trim().equals(query, ignoreCase = true) }
    val top = exact
        ?: raw.artists.firstOrNull { it.isLibraryItem }
        ?: raw.albums.firstOrNull { it.isLibraryItem }
        ?: raw.tracks.firstOrNull()
    val others = raw.albums + raw.artists + raw.playlists + raw.radio + raw.audiobooks + raw.podcasts
    fun MediaItem.shown() = mapper.listed(this, raw, held)
    return SearchResultsUi(
        query = query,
        top = top?.let { if (it in raw.tracks) FoundItem.Song(mapper.track(it)) else FoundItem.Other(it.shown()) },
        songs = raw.tracks.filter { it.uri != top?.uri }.map(mapper::track),
        items = others.filter { it.uri != top?.uri }.map { it.shown() },
    )
}

internal fun SearchResultsUi.withNear(near: List<MediaUi>): SearchResultsUi {
    val shown = items.map { it.key }.toSet() + top?.key
    val extra = near.filter { it.key !in shown }
    return if (top != null || extra.isEmpty()) {
        copy(items = items + extra)
    } else {
        copy(top = FoundItem.Other(extra.first()), items = items + extra.drop(1))
    }
}

@Immutable
data class SearchResultsUi(
    val query: String,
    val top: FoundItem? = null,
    val songs: List<TrackUi> = emptyList(),
    val items: List<MediaUi> = emptyList(),
) {
    val byKind: Map<MediaKind, List<MediaUi>> = items.groupBy { it.kind }

    val isEmpty: Boolean get() = top == null && songs.isEmpty() && items.isEmpty()
}

@Immutable
data class SearchUiState(
    val query: String = "",
    val searching: Boolean = false,
    val results: SearchResultsUi? = null,
    @StringRes val failure: Int? = null,
    val playingKey: String? = null,
)

@Composable
internal fun searchViewModel(graph: AppGraph, key: String? = null): SearchViewModel = viewModel(key = key) {
    SearchViewModel(
        handle = createSavedStateHandle(),
        search = { graph.data.session.api.search(it) },
        mapper = graph.mapper,
        playing = graph.playing.playingUri,
        library = graph.data.library.everything().map { items -> items.map(graph.mapper::media) },
    )
}
