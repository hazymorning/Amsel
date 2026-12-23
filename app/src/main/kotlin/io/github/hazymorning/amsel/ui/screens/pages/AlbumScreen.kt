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
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.TrackRow
import io.github.hazymorning.amsel.ui.components.click
import io.github.hazymorning.amsel.ui.components.numberLeadWidth
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.rowGlyphTop
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.TrackUi
import io.github.hazymorning.amsel.ui.model.ownPage
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.navigation.openMedia
import io.github.hazymorning.amsel.ui.rememberRetry
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun AlbumScreen(
    state: AlbumUiState,
    onBack: () -> Unit,
    onPlay: (shuffle: Boolean) -> Unit,
    onPlayTrack: (TrackUi) -> Unit,
    onMore: (MediaUi) -> Unit,
    onMoreTrack: (TrackUi) -> Unit,
    onOpen: (MediaUi) -> Unit,
    onOpenArtist: (String) -> Unit,
    onRetry: () -> Unit,
) {
    if (state.showUnavailable) {
        PageUnavailable(MediaKind.Album, R.string.pages_album_unavailable, onBack, onRetry)
        return
    }
    val album = state.album?.media
    val twoLines = state.album?.compilation == true
    val numbers = numberLeadWidth(state.tracks.maxOfOrNull { it.number ?: 0 } ?: 0)
    val trackInk = rowGlyphBottom(RowLead.Glyph, twoLines)
    val moreBy = album?.subtitle?.let { stringResource(R.string.pages_more_by, it) }
    val endsOnShelf = moreBy != null && state.moreByArtist.isNotEmpty()
    PageScaffold(album, onBack, bottom = if (endsOnShelf) Space.ListEnd else Space.ListEnd - trackInk) {
        item(key = "title") {
            val year = state.album?.year?.toString()
            PageTitle(
                album,
                onArtist = onOpenArtist,
                meta = if (state.tracksLoading) null else songsAndLength(state.tracks.size, state.durationSec, year),
                hasMeta = true,
            )
        }
        item(key = "actions") {
            PageActions(
                playing = false,
                onPlay = { onPlay(false) },
                start = shuffleGlyph { onPlay(true) },
                end = album?.let { moreGlyph(it.title) { onMore(it) } },
                listInk = rowGlyphTop(RowLead.Glyph, twoLines),
            )
        }
        if (state.tracksLoading) {
            trackRowBlocks(RowLead.Glyph, withSubtitle = twoLines)
        } else {
            items(state.tracks, key = { it.key }, contentType = { PageSlot.Track }) { track ->
                TrackRow(
                    track,
                    RowLead.Glyph,
                    onClick = { onPlayTrack(track) },
                    onMore = { onMoreTrack(track) },
                    playing = track.key == state.currentTrackKey,
                    subtitle = state.subtitleOf(track),
                    twoLines = twoLines,
                    leadWidth = numbers,
                )
            }
        }
        if (moreBy != null) pageShelf(moreBy, state.moreByArtist, trackInk, onOpen, onMore)
    }
}

@Composable
fun AlbumRoute(navigator: Navigator, key: String) {
    val graph = LocalContext.current.graph
    val actions = LocalAppActions.current
    val haptics = LocalHapticFeedback.current
    val vm = viewModel {
        AlbumViewModel(key, graph.pageSource(), graph.mapper, graph.playing.playingUri, graph.messages)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    AlbumScreen(
        state = state,
        onBack = { navigator.back() },
        onPlay = { shuffle ->
            graph.playback.play(listOf(key), shuffle = shuffle, title = state.album?.media?.title)
        },
        onPlayTrack = { track ->
            haptics.click()
            graph.playback.play(listOf(key), startItem = track.key, title = track.title)
        },
        onMore = { item -> actions.more(ActionTarget.Media(item, ownPage(item.key == key))) },
        onMoreTrack = { track ->
            actions.more(ActionTarget.Track(track.copy(albumKey = track.albumKey.takeUnless { it == key })))
        },
        onOpen = { item -> navigator.openMedia(item) },
        onOpenArtist = { artist -> navigator.open(Route.Artist(artist)) },
        onRetry = rememberRetry(vm::retry),
    )
}
