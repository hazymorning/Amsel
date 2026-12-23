package io.github.hazymorning.amsel.widget

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.components.ChoiceChipRow
import io.github.hazymorning.amsel.ui.components.FailedState
import io.github.hazymorning.amsel.ui.components.MediaRow
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.ScrollEdges
import io.github.hazymorning.amsel.ui.components.withTop
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.TrackUi
import io.github.hazymorning.amsel.ui.screens.library.LibraryKind
import io.github.hazymorning.amsel.ui.screens.library.LibraryUiState
import io.github.hazymorning.amsel.ui.screens.library.libraryViewModel
import io.github.hazymorning.amsel.ui.screens.search.SearchScreen
import io.github.hazymorning.amsel.ui.screens.search.searchViewModel
import io.github.hazymorning.amsel.ui.theme.Space
import kotlinx.coroutines.flow.flowOf

@Composable
fun WidgetPicker(onPick: (WidgetItem) -> Unit, onBack: () -> Unit) {
    val graph = LocalContext.current.graph
    val searchModel = searchViewModel(graph, key = "widget-pick")
    val libraryModel = libraryViewModel(graph, downloads = flowOf(emptyList()), key = "widget-library")
    val state by searchModel.state.collectAsStateWithLifecycle()
    val library by libraryModel.state.collectAsStateWithLifecycle()
    val media = { item: MediaUi -> onPick(WidgetItem(item.key, item.title, item.art?.coverUrl())) }
    val track = { item: TrackUi -> onPick(WidgetItem(item.key, item.title, item.art?.coverUrl())) }
    SearchScreen(
        state = state,
        onQueryChange = searchModel::onQueryChange,
        onPlayTrack = track,
        onOpen = media,
        onTrackMore = track,
        onMore = media,
        onRetry = searchModel::retry,
        bar = { PageTopBar(stringResource(R.string.widget_pick_title), onBack) },
        browse = { insets -> WidgetLibrary(library, libraryModel::selectKind, libraryModel::retry, media, insets) },
    )
}

@Composable
internal fun WidgetLibrary(
    state: LibraryUiState,
    onKind: (LibraryKind) -> Unit,
    onRetry: () -> Unit,
    onPick: (MediaUi) -> Unit,
    insets: PaddingValues,
) {
    val list = rememberLazyListState()
    ScrollEdges(list)
    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        contentPadding = insets.withTop(Space.HeaderToRows, bottom = Space.ListEnd),
    ) {
        state.kinds?.filter { it != LibraryKind.Downloads }?.takeIf { it.size > 1 }?.let { kinds ->
            item(key = KINDS, contentType = KINDS) {
                Column(Modifier.padding(bottom = Space.Part)) {
                    ChoiceChipRow(kinds, state.kind, onKind, label = { stringResource(it.label) })
                }
            }
        }
        if (state.offline || state.failure != null) {
            item(key = FAILURE, contentType = FAILURE) {
                FailedState(state.failure ?: PlaybackR.string.error_not_connected, onRetry)
            }
        } else {
            items(state.items, key = { it.key }, contentType = { ROW }) { item ->
                MediaRow(item, onClick = { onPick(item) }, onMore = { onPick(item) })
            }
        }
    }
}

private fun ArtRef.coverUrl(): String = (if (mosaic) quarters.firstOrNull() ?: this else this).sized(PICKED_COVER_PX)

private const val PICKED_COVER_PX = 256
private const val KINDS = "kinds"
private const val FAILURE = "failure"
private const val ROW = "row"
