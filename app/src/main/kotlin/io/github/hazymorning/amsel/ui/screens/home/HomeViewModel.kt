package io.github.hazymorning.amsel.ui.screens.home

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.retryWhileOpen
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.HomeSource
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.data.library.INDEXED_TYPES
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.SpokenWord
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lets the screen be drawn without a ViewModel. */
interface HomeEditor {
    fun startEditing() {}

    fun doneEditing() {}

    fun setOption(id: String, option: SectionOption) {}

    fun setRow(id: String, row: RecommendationRow) {}

    fun setLayout(id: String, layout: SectionLayout) {}

    fun setTitle(id: String, title: String?) {}

    fun setTitled(id: String, titled: Boolean) {}

    /** Moves section [id] to [index] among all sections. */
    fun move(id: String, index: Int) {}

    fun moveUp(id: String) {}

    fun moveDown(id: String) {}

    fun remove(id: String) {}

    /** A section of [option], or of a music service's [row], at Home's end. */
    fun add(option: SectionOption, row: RecommendationRow? = null) {}

    /** The default sections again; the pins are kept. */
    fun reset() {}

    /** [order]: section [id]'s pin URIs in their new order. */
    fun arrangePins(id: String, order: List<String>) {}

    object None : HomeEditor
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val handle: SavedStateHandle,
    private val home: HomeSource,
    session: StateFlow<SessionState>,
    /** While syncing, an index-backed section still empty on its kind's first sync is loading. */
    indexSyncing: Flow<Boolean>,
    /** The kinds the index has synced at least once (LibraryRepository.synced). */
    indexSynced: Flow<Set<MediaType>>,
    libraryEmpty: Flow<Boolean>,
    private val mapper: UiMapper,
    private val messages: MessageController,
    spokenWord: Flow<SpokenWord> = flowOf(SpokenWord()),
    speakers: Flow<HomeSpeakers> = flowOf(HomeSpeakers()),
    editOnly: Boolean = false,
) : ViewModel(),
    HomeEditor {
    // Saved, so an edit sheet restored after process death opens in edit mode again.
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
            // Only a Home with nothing to show asks the index, so no other state waits for it.
            if (state.showsNothing) libraryEmpty.map { state.copy(libraryEmpty = it) } else flowOf(state)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            // Computed from the cache, so launch shows no skeleton flash.
            homeState(
                HomeInputs(
                    home.layout.value,
                    home.items.value,
                    isOffline(session.value),
                    firstSyncs = emptySet(),
                ),
                editing = editing.value,
                mapper::media,
            ),
        )

    init {
        // Asked each time editing starts, so the What sheet lists what the music services offer then. Without an
        // answer it lists Home's own options only.
        viewModelScope.launch { editing.filter { it }.collect { orNullOnFailure { home.loadRows() } } }
    }

    /** A pull at Home's top: every section anew, random albums too. */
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

    override fun startEditing() {
        handle[EDITING] = true
    }

    override fun doneEditing() {
        handle[EDITING] = false
    }

    override fun setOption(id: String, option: SectionOption) =
        editSection(id, R.string.home_pins_removed) { it.setOption(id, option) }

    override fun setRow(id: String, row: RecommendationRow) =
        editSection(id, R.string.home_pins_removed) { it.setRow(id, row) }

    override fun setLayout(id: String, layout: SectionLayout) = edit { it.setLayout(id, layout) }

    override fun setTitle(id: String, title: String?) = edit { it.setTitle(id, title) }

    override fun setTitled(id: String, titled: Boolean) = edit { it.setTitled(id, titled) }

    override fun move(id: String, index: Int) = edit { it.move(id, index) }

    override fun moveUp(id: String) = edit { it.moveUp(id) }

    override fun moveDown(id: String) = edit { it.moveDown(id) }

    override fun remove(id: String) = editSection(id, R.string.home_section_removed) { it.remove(id) }

    override fun add(option: SectionOption, row: RecommendationRow?) = edit { it.add(option, row) }

    override fun reset() = edit { it.reset() }

    override fun arrangePins(id: String, order: List<String>) = edit { it.arrangePins(id, order) }

    // A section's pins were each chosen: when they go, [gone] says so with Undo, which puts the section back as it was.
    private fun editSection(id: String, @StringRes gone: Int, change: (HomeLayout) -> HomeLayout) {
        val sections = home.layout.value?.sections.orEmpty()
        val index = sections.indexOfFirst { it.id == id }
        val before = sections.getOrNull(index)?.takeIf { it.pins.isNotEmpty() } ?: return edit(change = change)
        edit(
            done = {
                val after = home.layout.value?.sections?.firstOrNull { it.id == id }
                if (after?.pins != before.pins) messages.showUndo(gone) { edit { it.restore(before, index) } }
            },
            change = change,
        )
    }

    /** [done] runs once the change is stored, even if a section it shows could not load. */
    private fun edit(done: () -> Unit = {}, change: (HomeLayout) -> HomeLayout) {
        viewModelScope.launch {
            try {
                home.edit(change)
            } catch (e: IOException) {
                messages.show(R.string.home_edit_failed, retry = { edit(done, change) })
                return@launch
            } catch (e: MaException) {
                messages.show(failureText(e), retry = ::reloadFailed)
            }
            done()
        }
    }

    /** Reloads only the sections that failed to load after an edit. */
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

// Only a failed connection counts: while restoring or connecting the skeleton shows, as "Can't reach
// Music Assistant" would be wrong then.
internal fun isOffline(session: SessionState): Boolean = session is SessionState.Offline
