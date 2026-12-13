package io.github.hazymorning.amsel.ui.screens.home

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.data.home.HomeItem
import io.github.hazymorning.amsel.data.home.HomeSource
import io.github.hazymorning.amsel.data.home.SectionItems
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.data.home.SectionSource
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SeeAllViewModel(
    private val option: SectionOption,
    home: HomeSource,
    private val load: suspend (SectionOption) -> SectionItems,
    private val media: (HomeItem) -> MediaUi,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    // Home's cached fallback titles the page until it loads: Recently played may list the library's
    // albums.
    private val _state =
        MutableStateFlow(
            SeeAllUiState(
                option,
                loading = true,
                fallback =
                    home.items.value?.get(option)?.fallback == true,
            ),
        )
    val state: StateFlow<SeeAllUiState> = _state.asStateFlow()
    private var asking: Job? = null

    init {
        reload()
        viewModelScope.launch { home.changes.filter { it == option }.collect { ask() } }
    }

    fun retry() = reload()

    /** Shows the skeleton until the answer: on open and on Retry. */
    private fun reload() {
        _state.update { it.copy(loading = true, failure = null) }
        ask()
    }

    /** The latest ask wins; the current list stays until its answer. */
    private fun ask() {
        asking?.cancel()
        asking = viewModelScope.launch {
            val loaded = try {
                load(option)
            } catch (e: MaException) {
                return@launch failed(e)
            }
            // A full listing is mapped off the main thread.
            val items = withContext(worker) { loaded.items.map(media) }
            _state.value = SeeAllUiState(option, items, fallback = loaded.fallback)
        }
    }

    private fun failed(error: Exception) = _state.update {
        if (it.items.isEmpty()) it.copy(loading = false, failure = failureText(error)) else it.copy(loading = false)
    }
}

@Immutable
data class SeeAllUiState(
    val option: SectionOption,
    val items: List<MediaUi> = emptyList(),
    val loading: Boolean = false,
    @StringRes val failure: Int? = null,
    /** Recently played found nothing and lists the library's albums ("Your albums"). */
    val fallback: Boolean = false,
) {
    // A music service's row of albums lists as albums do; a row of other kinds or of several, as rows.
    val grid: Boolean
        get() = option.source == SectionSource.Albums ||
            (option == SectionOption.Recommendations && items.isNotEmpty() && items.all { it.kind == MediaKind.Album })
}
