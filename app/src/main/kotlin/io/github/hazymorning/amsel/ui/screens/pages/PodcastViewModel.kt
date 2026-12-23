package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.api.EPISODE_PAGE
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.retryWhileOpen
import io.github.hazymorning.amsel.data.CachedPage
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.data.library.ProgressUpdate
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.MediaUi
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PodcastViewModel(
    private val key: String,
    private val source: PageSource,
    private val mapper: UiMapper,
    playing: Flow<String?>,
    private val messages: MessageController,
) : ViewModel() {
    private val page = MutableStateFlow(PodcastUiState(loading = true))
    private val loader = PageLoader(viewModelScope, source) { load() }
    private val retryLoad = retryWhileOpen(messages, ::retry)
    private var more: Job? = null
    private var next: Int? = null

    val state: StateFlow<PodcastUiState> = combine(page, source.row(key), playing) { page, row, uri ->
        shown(page, row).copy(currentKey = uri)
    }.stateIn(viewModelScope, WhileShown, page.value)

    init {
        loader.load()
        viewModelScope.launch { source.progress.collect { update -> page.update { it.with(update) } } }
    }

    fun retry() = loader.load()

    // The index row gives the header until the server answers.
    private fun shown(page: PodcastUiState, row: LibraryItemEntity?): PodcastUiState {
        val podcast = page.podcast ?: row?.let(mapper::media) ?: return page
        return page.copy(podcast = mapper.following(row, podcast))
    }

    private suspend fun PageLoad.load() {
        more?.cancel()
        page.update { it.copy(loading = true, unavailable = false) }
        val item = ask { source.item(key) }
        val newest = ask { source.episodes(key, 0, EPISODE_PAGE) }
        if (first) source.shown(key)?.let { last -> page.update { it.from(last) } }
        val episodes = newest.await()
        if (episodes != null) next = episodes.next
        val podcast = item.await()
        page.update {
            it.copy(
                podcast = podcast?.let(mapper::media) ?: it.podcast,
                episodes = episodes?.items?.let { items -> episodesAfter(emptyList(), items) } ?: it.episodes,
                complete = episodes?.complete ?: it.complete,
                loading = false,
                loadingMore = false,
                unavailable = podcast == null || episodes == null,
                moreFailed = false,
            )
        }
        messages.loadFailed(failure, shown(page.value, source.row(key).first()).showUnavailable, retryLoad)
        if (podcast != null && episodes != null) source.keep(key, CachedPage(podcast, episodes.items))
    }

    private fun PodcastUiState.from(last: CachedPage) = copy(
        podcast = podcast ?: mapper.media(last.item),
        episodes = episodes.ifEmpty { episodesAfter(emptyList(), last.rows) },
    )

    // Never during a reload, which would count from the old list, and not again after a failure until Retry.
    fun loadMore() {
        val shown = page.value
        if (shown.complete || shown.loading || shown.moreFailed || shown.episodes.isEmpty()) return
        if (more?.isActive == true || loader.loading) return
        val from = next ?: return
        more = viewModelScope.launch {
            page.update { it.copy(loadingMore = true) }
            val more = orNullOnFailure { source.episodes(key, from, EPISODE_PAGE) }
            if (more != null) next = more.next
            page.update {
                if (more == null) {
                    it.copy(loadingMore = false, moreFailed = true)
                } else {
                    val episodes = episodesAfter(it.episodes, more.items)
                    // A page that adds nothing new would only be asked for again, so the list is complete.
                    it.copy(
                        episodes = episodes,
                        loadingMore = false,
                        complete = more.complete || episodes.size == it.episodes.size,
                    )
                }
            }
        }
    }

    fun retryMore() {
        page.update { it.copy(moreFailed = false) }
        loadMore()
    }

    // Each episode once: a feed may repeat one.
    private fun episodesAfter(shown: List<EpisodeUi>, items: List<MediaItem>) =
        (shown + items.map(mapper::episode)).distinctBy { it.media.key }
}

@Immutable
data class EpisodeUi(val media: MediaUi, val date: LocalDate?)

@Immutable
data class PodcastUiState(
    val podcast: MediaUi? = null,
    val episodes: List<EpisodeUi> = emptyList(),
    val currentKey: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val complete: Boolean = false,
    val unavailable: Boolean = false,
    val moreFailed: Boolean = false,
) {
    val showUnavailable: Boolean = unavailable && (podcast == null || episodes.isEmpty())

    val episodesLoading: Boolean = episodes.isEmpty() && loading

    val isEmpty: Boolean = !loading && !unavailable && episodes.isEmpty()

    fun with(progress: ProgressUpdate): PodcastUiState {
        if (episodes.none { it.media.key == progress.uri }) return this
        return copy(
            episodes = episodes.map {
                if (it.media.key == progress.uri) it.copy(media = it.media.with(progress)) else it
            },
        )
    }
}
