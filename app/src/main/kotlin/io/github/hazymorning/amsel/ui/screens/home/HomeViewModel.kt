package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.retryWhileOpen
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.HomeSection
import io.github.hazymorning.amsel.data.home.HomeSource
import io.github.hazymorning.amsel.data.library.INDEXED_TYPES
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.SpokenWord
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val handle: SavedStateHandle,
    private val home: HomeSource,
    private val session: StateFlow<SessionState>,
    /** While syncing, an index-backed section still empty on its kind's first sync is loading. */
    indexSyncing: Flow<Boolean>,
    indexSynced: Flow<Set<MediaType>>,
    libraryEmpty: Flow<Boolean>,
    private val mapper: UiMapper,
    private val messages: MessageController,
    spokenWord: Flow<SpokenWord>,
    speakers: Flow<HomeSpeakers>,
    editOnly: Boolean,
) : ViewModel() {
    private val editing = handle.getStateFlow(EDITING, editOnly)

    private val refreshing = MutableStateFlow(false)

    private val inputs = combine(
        home.layout,
        home.items,
        session.map(::isOffline).distinctUntilChanged(),
        combine(indexSyncing, indexSynced) { syncing, synced ->
            if (syncing) INDEXED_TYPES.toSet() - synced else emptySet()
        }.distinctUntilChanged(),
        speakers.distinctUntilChanged(),
    ) { layout, items, offline, firstSyncs, speakers -> HomeInputs(layout, items, offline, firstSyncs, speakers) }

    val state: StateFlow<HomeUiState> =
        combine(
            inputs,
            editing,
            spokenWord.distinctUntilChanged(),
            home.rows,
            refreshing,
        ) { inputs, editing, held, rows, refreshing ->
            homeState(inputs, editing, mapper::media).copy(spoken = held, rows = rows, refreshing = refreshing)
        }.flatMapLatest { state ->
            if (state.showsNothing) libraryEmpty.map { state.copy(libraryEmpty = it) } else flowOf(state)
        }.stateIn(viewModelScope, WhileShown, firstState())

    private fun firstState(): HomeUiState {
        val inputs = HomeInputs(home.layout.value, home.items.value, isOffline(session.value), firstSyncs = emptySet())
        return homeState(inputs, editing.value, mapper::media)
    }

    init {
        // Asked each time editing starts, so the What sheet lists what the music services offer then.
        viewModelScope.launch { editing.filter { it }.collect { orNullOnFailure { home.loadRows() } } }
    }

    fun refresh() {
        if (!refreshing.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                home.refresh(reshuffle = true)
            } catch (e: MaException) {
                messages.show(R.string.home_refresh_failed, retry = retryWhileOpen(messages, ::refresh))
            } finally {
                refreshing.value = false
            }
        }
    }

    fun setEditing(on: Boolean) {
        handle[EDITING] = on
    }

    fun edit(change: HomeLayout.() -> HomeLayout) {
        val before = home.layout.value
        viewModelScope.launch {
            try {
                home.edit(change)
            } catch (e: IOException) {
                messages.show(R.string.home_edit_failed, retry = { edit(change) })
                return@launch
            } catch (e: MaException) {
                messages.show(failureText(e), retry = ::reloadFailed)
            }
            offerPinsBack(before?.sections.orEmpty(), home.layout.value?.sections.orEmpty())
        }
    }

    // Each pin was chosen: a section that loses them all, by going or by showing something else, can be brought back.
    private fun offerPinsBack(before: List<HomeSection>, after: List<HomeSection>) {
        val index = before.indexOfFirst { old ->
            old.pins.isNotEmpty() && after.none { it.id == old.id && it.pins.isNotEmpty() }
        }
        val lost = before.getOrNull(index) ?: return
        val stays = after.any { it.id == lost.id }
        messages.showUndo(if (stays) R.string.home_pins_removed else R.string.home_section_removed) {
            edit { restore(lost, index) }
        }
    }

    private fun reloadFailed() {
        viewModelScope.launch {
            try {
                home.reloadFailed()
            } catch (e: MaException) {
                messages.show(failureText(e), retry = ::reloadFailed)
            }
        }
    }

    private companion object {
        const val EDITING = "editing"
    }
}

// Speakers reduced to their names, so a song or a volume step on any speaker does not rebuild Home.
@Immutable
data class HomeSpeakers(val all: List<SpeakerUi> = emptyList(), val inUse: SpeakerUi? = null) {
    fun named(id: String): SpeakerUi? = inUse?.takeIf { it.id == id } ?: all.firstOrNull { it.id == id }

    companion object {
        fun of(all: List<SpeakerUi>, inUse: SpeakerUi?) = HomeSpeakers(all.map { it.nameOnly() }, inUse?.nameOnly())

        private fun SpeakerUi.nameOnly() = SpeakerUi(id, name, isPhone)
    }
}

// Only a failed connection counts: while connecting, "Can't reach Music Assistant" would be wrong.
internal fun isOffline(session: SessionState): Boolean = session is SessionState.Offline
