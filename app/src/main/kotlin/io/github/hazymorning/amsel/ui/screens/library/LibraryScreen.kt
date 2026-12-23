package io.github.hazymorning.amsel.ui.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.app.Tip
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.AmselPullToRefresh
import io.github.hazymorning.amsel.ui.components.FailedState
import io.github.hazymorning.amsel.ui.components.MaterialScreen
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.TabTitleCapTop
import io.github.hazymorning.amsel.ui.components.rememberChipRowState
import io.github.hazymorning.amsel.ui.components.rememberSideSwipeState
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.rememberOpenItem
import io.github.hazymorning.amsel.ui.rememberRetry

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onSelectKind: (LibraryKind) -> Unit,
    onSort: (LibrarySort) -> Unit,
    onOpen: (MediaUi) -> Unit,
    onMore: (MediaUi) -> Unit,
    onOpenWebUi: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
) {
    val positions = rememberSaveable(saver = LibraryScrollPositions.Saver) { LibraryScrollPositions() }
    val scroll = positions[state.kind]
    val unavailable = state.offline || state.failure != null
    var titleHeight by remember { mutableIntStateOf(0) }
    val scrolled by remember(scroll, unavailable) {
        derivedStateOf { !unavailable && (scroll.index > 0 || (titleHeight > 0 && scroll.offset >= titleHeight)) }
    }
    val select: (LibraryKind) -> Unit = { kind ->
        if (kind != state.kind) positions.handOver(state.kind, kind)
        onSelectKind(kind)
    }
    val kinds = state.kinds.orEmpty()
    val swipe = rememberSideSwipeState(state.kind, order = kinds, enabled = kinds.size > 1) { forward ->
        select(kinds[(kinds.indexOf(state.kind) + if (forward) 1 else -1).mod(kinds.size)])
    }
    val chips = rememberChipRowState()
    val header: @Composable () -> Unit = {
        LibraryHeader(state, select, onSort, chips, onTitleHeight = { titleHeight = it })
    }
    MaterialScreen(
        bar = { PageTopBar(stringResource(state.kind.label), onBack = null, showTitle = scrolled) },
        barShown = scrolled,
    ) { insets ->
        Box(Modifier.fillMaxSize().then(swipe.detect)) {
            when {
                unavailable -> Column(Modifier.fillMaxSize().padding(insets)) {
                    header()
                    FailedState(
                        state.failure ?: PlaybackR.string.error_not_connected,
                        onRetry,
                        Modifier.fillMaxWidth().weight(1f),
                    )
                }

                state.pending || state.loading -> LibrarySkeleton(state.kind, insets, state.loading, header)

                else -> AmselPullToRefresh(
                    state.refreshing,
                    onRefresh,
                    firstLine = TabTitleCapTop,
                    modifier = Modifier.fillMaxSize(),
                    scroll = scroll.state.takeUnless { state.isEmpty },
                ) { itemActions ->
                    val fill = Modifier.fillMaxSize()
                    val itemModifier = Modifier.semantics { customActions = itemActions }.then(swipe.follow)
                    if (state.isEmpty) {
                        KindEmptyState(state.kind, insets, onOpenWebUi, fill, itemModifier, header)
                    } else {
                        when (scroll) {
                            is KindScrollState.Rows ->
                                RowList(state, scroll.state, insets, onOpen, onMore, fill, itemModifier, header)

                            is KindScrollState.Covers ->
                                CoverGrid(state, scroll.state, insets, onOpen, onMore, fill, itemModifier, header)
                        }
                        if (state.letters.isNotEmpty()) {
                            LetterScrubber(state.letters, scroll, Modifier.align(Alignment.TopEnd))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LibraryRoute(navigator: Navigator, only: LibraryKind? = null) {
    val graph = LocalContext.current.graph
    val actions = LocalAppActions.current
    val viewModel = libraryViewModel(graph, graph.downloading.rows, only)
    val state by viewModel.state.collectAsStateWithLifecycle()
    LibraryScreen(
        state = state,
        onSelectKind = viewModel::selectKind,
        onSort = viewModel::sort,
        onOpen = rememberOpenItem(navigator),
        onMore = {
            graph.tips.seen(Tip.More)
            actions.more(ActionTarget.Media(it))
        },
        onOpenWebUi = actions::openWebUi,
        onRetry = rememberRetry(viewModel::retry),
        onRefresh = viewModel::refresh,
    )
}
