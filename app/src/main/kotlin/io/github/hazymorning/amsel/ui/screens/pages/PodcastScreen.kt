package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.data.downloads.DownloadState
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.EmptyState
import io.github.hazymorning.amsel.ui.components.LoadAhead
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.TextAction
import io.github.hazymorning.amsel.ui.components.click
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.rowGlyphTop
import io.github.hazymorning.amsel.ui.components.trimStartBearing
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.rememberRetry
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun PodcastScreen(
    state: PodcastUiState,
    downloads: Map<String, DownloadState>,
    onBack: () -> Unit,
    onPlayEpisode: (MediaUi) -> Unit,
    onMore: (MediaUi) -> Unit,
    onMoreEpisode: (MediaUi) -> Unit,
    onLoadMore: () -> Unit,
    onRetryMore: () -> Unit,
    onRetry: () -> Unit,
) {
    if (state.showUnavailable) {
        PageUnavailable(MediaKind.Podcast, R.string.pages_podcast_unavailable, onBack, onRetry)
        return
    }
    val list = rememberLazyListState()
    LoadAhead(list, onNearEnd = onLoadMore)
    PageScaffold(
        state.podcast,
        onBack,
        bottom = Space.ListEnd - rowGlyphBottom(RowLead.None, twoLines = true),
        list = list,
        onMore = onMore,
    ) {
        item(key = "title") { PageTitle(state.podcast) }
        if (state.isEmpty) {
            item(key = "empty") { EmptyState(icon = null, stringResource(R.string.pages_podcast_empty)) }
        } else {
            item(key = "gap") {
                Spacer(Modifier.height(Space.HeaderToList - rowGlyphTop(RowLead.None, twoLines = true)))
            }
        }
        if (state.episodesLoading) {
            trackRowBlocks(RowLead.None, withSubtitle = true)
        } else {
            items(state.episodes, key = { it.media.key }, contentType = { PageSlot.Track }) { episode ->
                val media = episode.media
                EpisodeRow(
                    episode,
                    downloads[media.key],
                    playing = media.key == state.currentKey,
                    onClick = { onPlayEpisode(media) },
                    onMore = { onMoreEpisode(media) },
                )
            }
            if (state.loadingMore) trackRowBlocks(RowLead.None, withSubtitle = true, count = MORE_BLOCKS)
            if (state.moreFailed) item(key = "more_failed") { MoreFailed(onRetryMore) }
        }
    }
}

private const val MORE_BLOCKS = 2

@Composable
private fun MoreFailed(onRetry: () -> Unit) {
    val style = MaterialTheme.typography.bodyMedium
    val text = stringResource(R.string.pages_podcast_more_failed)
    Row(
        Modifier.fillMaxWidth().padding(start = Keyline.Margin, end = Keyline.Margin, top = Space.Sibling),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).trimStartBearing(text, style),
        )
        TextAction(stringResource(R.string.retry), onRetry)
    }
}

/** An episode plays on its own, and the server resumes it. */
@Composable
fun PodcastRoute(navigator: Navigator, key: String) {
    val graph = LocalContext.current.graph
    val actions = LocalAppActions.current
    val haptics = LocalHapticFeedback.current
    val vm = viewModel {
        PodcastViewModel(key, graph.pageSource(), graph.mapper, graph.playing.playingUri, graph.messages)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val all = graph.data.downloads.all.collectAsStateWithLifecycle()
    val keys = remember(state.episodes) { state.episodes.mapTo(HashSet()) { it.media.key } }
    val downloads by remember(keys) {
        derivedStateOf { all.value.filterKeys(keys::contains).mapValues { it.value.state } }
    }
    PodcastScreen(
        state = state,
        downloads = downloads,
        onBack = { navigator.back() },
        onPlayEpisode = { episode ->
            haptics.click()
            graph.playback.playOrPause(episode.key, episode.title)
        },
        onMore = { podcast -> actions.more(ActionTarget.Media(podcast)) },
        onMoreEpisode = { episode ->
            val podcast = state.podcast
            val shown = episode.copy(
                subtitle = podcast?.title ?: episode.subtitle,
                art = episode.art ?: podcast?.art,
                // This is its podcast's page, so the menu offers no way there.
                parentKey = null,
            )
            actions.more(ActionTarget.Media(shown))
        },
        onLoadMore = vm::loadMore,
        onRetryMore = rememberRetry(vm::retryMore),
        onRetry = rememberRetry(vm::retry),
    )
}
