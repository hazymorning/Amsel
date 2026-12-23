package io.github.hazymorning.amsel.ui.screens.pages

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.TrackUi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class SimilarSongsViewModel(
    private val key: String,
    private val source: PageSource,
    private val mapper: UiMapper,
    playing: Flow<String?>,
) : ViewModel() {
    private val page = MutableStateFlow(SimilarSongsUiState(loading = true))
    private val loader = PageLoader(viewModelScope, source) { load() }

    val state: StateFlow<SimilarSongsUiState> = combine(page, playing) { page, uri ->
        page.copy(currentTrackKey = uri)
    }.stateIn(viewModelScope, WhileShown, page.value)

    init {
        loader.load()
    }

    fun retry() = loader.load()

    private suspend fun PageLoad.load() {
        page.value = SimilarSongsUiState(loading = true)
        val seed = async { orNullOnFailure { source.item(key) } }
        val found = ask {
            try {
                source.similarSongs(key)
            } catch (_: MaCommandException) {
                // No music service knows the song: nothing to show or retry.
                emptyList()
            }
        }.await()
        page.value = SimilarSongsUiState(
            songs = found.orEmpty().similarTo(key, seed.await()).map(mapper::track),
            failure = failure?.let(::failureText),
        )
    }
}

@Immutable
data class SimilarSongsUiState(
    val songs: List<TrackUi> = emptyList(),
    val currentTrackKey: String? = null,
    val loading: Boolean = false,
    @StringRes val failure: Int? = null,
) {
    fun from(track: TrackUi): List<String> = songs.drop(songs.indexOf(track).coerceAtLeast(0)).map { it.key }
}
