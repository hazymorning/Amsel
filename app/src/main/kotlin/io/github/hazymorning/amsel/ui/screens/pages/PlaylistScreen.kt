package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.EmptyState
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.TrackRow
import io.github.hazymorning.amsel.ui.components.click
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.rowGlyphTop
import io.github.hazymorning.amsel.ui.model.ActionsContext
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.ownPage
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.rememberRetry
import io.github.hazymorning.amsel.ui.theme.Space
import kotlinx.coroutines.flow.filter

@Composable
fun PlaylistScreen(
    state: PlaylistUiState,
    onBack: () -> Unit,
    onPlay: (shuffle: Boolean) -> Unit,
    onPlayRow: (PlaylistRow) -> Unit,
    onMore: (MediaUi) -> Unit,
    onMoreRow: (PlaylistRow) -> Unit,
    onRetry: () -> Unit,
) {
    if (state.showUnavailable) {
        PageUnavailable(MediaKind.Playlist, R.string.pages_playlist_unavailable, onBack, onRetry)
        return
    }
    val playlist = state.playlist?.media
    PageScaffold(
        playlist,
        onBack,
        bottom = Space.ListEnd - rowGlyphBottom(RowLead.Cover, twoLines = true),
        onMore = onMore.takeIf { state.isEmpty },
    ) {
        item(key = "title") {
            val known = !state.tracksLoading && state.complete
            PageTitle(
                playlist,
                line = playlist?.subtitle?.let { stringResource(R.string.pages_playlist_by, it) },
                meta = if (known) songsAndLength(state.rows.size, state.durationSec) else null,
                hasMeta = !state.isEmpty,
            )
        }
        if (state.isEmpty) {
            item(key = "empty") { EmptyState(icon = null, stringResource(R.string.pages_playlist_empty)) }
        } else {
            item(key = "actions") {
                PageActions(
                    playing = false,
                    onPlay = { onPlay(false) },
                    start = shuffleGlyph { onPlay(true) },
                    end = playlist?.let { moreGlyph(it.title) { onMore(it) } },
                    listInk = rowGlyphTop(RowLead.Cover, twoLines = true),
                )
            }
        }
        if (state.tracksLoading) {
            trackRowBlocks(RowLead.Cover, withSubtitle = true)
        } else {
            items(state.rows, key = { it.key }, contentType = { PageSlot.Track }) { row ->
                TrackRow(
                    row.track,
                    RowLead.Cover,
                    onClick = { onPlayRow(row) },
                    onMore = { onMoreRow(row) },
                    playing = row.track.key == state.currentTrackKey,
                    showAlbum = true,
                )
            }
        }
    }
}

@Composable
fun PlaylistRoute(navigator: Navigator, key: String) {
    val graph = LocalContext.current.graph
    val actions = LocalAppActions.current
    val haptics = LocalHapticFeedback.current
    val vm = viewModel {
        val edits = graph.playlists.edits.filter { it.playlistKey == key }
        PlaylistViewModel(key, graph.pageSource(), graph.mapper, graph.playing.playingUri, edits, graph.messages)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    PlaylistScreen(
        state = state,
        onBack = { navigator.back() },
        onPlay = { shuffle ->
            graph.playback.play(listOf(key), shuffle = shuffle, title = state.playlist?.media?.title)
        },
        onPlayRow = { row ->
            haptics.click()
            // The server starts a playlist at start_item's first copy, so a later copy plays as a list from there.
            if (row.nth == 1) {
                graph.playback.play(listOf(key), startItem = row.track.key, title = row.track.title)
            } else {
                val fromHere = state.rows.dropWhile { it.key != row.key }
                graph.playback.play(fromHere.map { it.track.key }, title = row.track.title)
            }
        },
        onMore = { item -> actions.more(ActionTarget.Media(item, ownPage(item.key == key))) },
        onMoreRow = { row ->
            // Edits need a library playlist's id, and positions hold only once every page is in: a removal before then
            // could name the wrong row.
            val ownList = state.playlist?.editable == true && ItemUri.parse(key)?.isLibraryItem == true
            val target = if (ownList && state.complete) {
                ActionTarget.Track(
                    row.track,
                    ActionsContext.EditablePlaylist,
                    playlistKey = key,
                    position = row.position,
                    playlistName = state.playlist?.media?.title,
                )
            } else {
                ActionTarget.Track(row.track)
            }
            actions.more(target)
        },
        onRetry = rememberRetry(vm::retry),
    )
}
