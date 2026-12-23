package io.github.hazymorning.amsel.ui.screens.library

import androidx.compose.runtime.Composable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.MaUser
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.retryWhileOpen
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.serverStatusOf
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val handle: SavedStateHandle,
    private val observe: (MediaType, LibrarySort) -> Flow<List<LibraryItemEntity>>,
    syncing: Flow<Boolean>,
    synced: Flow<Set<MediaType>>,
    failures: Flow<Map<MediaType, MaException>>,
    session: Flow<SessionState>,
    user: Flow<MaUser?>,
    private val mapper: UiMapper,
    private val resync: suspend (MediaType) -> Unit,
    private val messages: MessageController,
    held: Flow<Set<MediaType>>,
    arranged: Flow<List<LibraryKind>>,
    playing: Flow<Set<String>>,
    private val downloads: Flow<List<MediaUi>>,
    only: LibraryKind?,
    private val background: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val kinds: Flow<List<LibraryKind>> = if (only != null) {
        flowOf(listOf(only))
    } else {
        combine(arranged, held, downloads.map { it.isNotEmpty() }.distinctUntilChanged(), ::libraryKinds)
            .distinctUntilChanged()
            .shareIn(viewModelScope, WhileShown, replay = 1)
    }

    private val selection = combine(
        handle.getStateFlow<String?>(KIND, null),
        handle.getStateFlow<String?>(SORT, null),
        kinds,
    ) { kind, sort, shown ->
        selectionOf(kind, sort).let { if (it.kind in shown) it else it.copy(kind = shown.first()) }
    }.distinctUntilChanged()

    private val you: Flow<Set<String>> = user
        .map { u -> setOfNotNull(u?.username, u?.displayName).map { it.trim().lowercase() }.toSet() }
        .distinctUntilChanged()

    private val seen = ConcurrentHashMap<LibrarySelection, LibraryPage>()

    // The selection switches together with its list, so nothing flashes; past PENDING_MS without an answer it shows as
    // loading.
    private val pages: Flow<LibraryPage> = selection.flatMapLatest { selected ->
        val indexed = indexedPage(selected) ?: return@flatMapLatest downloads.map { LibraryPage(selected, it) }
        channelFlow {
            seen[selected]?.let { send(it) }
            launch {
                delay(PENDING_MS)
                send(seen[selected] ?: LibraryPage(selected, items = null))
            }
            indexed.withIndex().collect { (n, page) ->
                seen[selected] = page
                send(page)
                if (n == 0) launch(background) { loadOtherKinds(selected.sort) }
            }
        }
    }

    /** Null for the downloads: they are not in the index, and their order is fixed, newest first. */
    private fun indexedPage(selected: LibrarySelection): Flow<LibraryPage>? {
        val rows = observe(selected.kind.type ?: return null, selected.sort).distinctUntilChanged()
        return combine(rows, you) { entities, you -> pageOf(selected, entities, mapper, you) }.flowOn(background)
    }

    private suspend fun loadOtherKinds(sort: LibrarySort) {
        for (kind in kinds.first()) {
            val other = LibrarySelection(kind, sort)
            if (!seen.containsKey(other)) indexedPage(other)?.let { seen[other] = it.first() }
        }
    }

    private val refreshing = MutableStateFlow<LibraryKind?>(null)
    private val syncs = mutableMapOf<LibraryKind, Job>()

    val state: StateFlow<LibraryUiState> = combine(
        pages,
        combine(syncing, synced, failures, ::Triple),
        session.map(::serverStatusOf).distinctUntilChanged(),
        refreshing,
        kinds,
    ) { page, (syncing, synced, failures), status, refreshed, kinds ->
        val kind = page.selection.kind
        val pulled = kind == refreshed
        val state = libraryState(page, syncing && !pulled, status, synced = kind.type == null || kind.type in synced)
        state.copy(
            failure = if (state.isEmpty) failures[kind.type]?.let(::failureText) else null,
            refreshing = pulled,
            kinds = kinds,
            single = only != null,
        )
    }.combine(playing) { state, playing -> state.copy(playing = playing) }
        .stateIn(
            viewModelScope,
            WhileShown,
            selectionOf(only?.name ?: handle[KIND], handle[SORT]).let {
                LibraryUiState(kind = it.kind, sort = it.sort, pending = true, kinds = null, single = only != null)
            },
        )

    fun selectKind(kind: LibraryKind) {
        handle[KIND] = kind.name
    }

    fun sort(sort: LibrarySort) {
        handle[SORT] = sort.name
    }

    fun refresh() = sync(state.value.kind, pulled = true)

    /** Offline there is no failure to retry: the reconnect that Retry also starts syncs the kind. */
    fun retry() {
        if (state.value.failure != null) sync(state.value.kind, pulled = false)
    }

    private fun sync(kind: LibraryKind, pulled: Boolean) {
        val type = kind.type ?: return
        if (syncs[kind]?.isActive == true) return
        if (pulled) refreshing.value = kind
        syncs[kind] = viewModelScope.launch {
            val failure = failureOf { resync(type) }
            refreshing.compareAndSet(kind, null)
            if (failure == null || !pulled) return@launch
            messages.show(
                R.string.library_refresh_failed,
                retry = retryWhileOpen(messages) { sync(kind, pulled = true) },
            )
        }
    }

    private companion object {
        const val KIND = "kind"
        const val SORT = "sort"
        const val PENDING_MS = 100L
    }
}

@Composable
internal fun libraryViewModel(
    graph: AppGraph,
    downloads: Flow<List<MediaUi>>,
    only: LibraryKind? = null,
    key: String? = null,
): LibraryViewModel = viewModel(key = key) {
    val data = graph.data
    LibraryViewModel(
        handle = createSavedStateHandle(),
        observe = data.library::observe,
        syncing = data.library.syncing,
        synced = data.library.synced,
        failures = data.library.failures,
        session = data.session.state,
        user = data.session.user,
        mapper = graph.mapper,
        resync = { type -> data.library.syncType(type, data.session.client.server()) },
        messages = graph.messages,
        held = data.library.heldTypes,
        arranged = data.prefs.prefs.map { LibraryKind.arrangement(it?.libraryKinds).visible },
        playing = graph.playing.playingContext,
        downloads = downloads,
        only = only,
    )
}
