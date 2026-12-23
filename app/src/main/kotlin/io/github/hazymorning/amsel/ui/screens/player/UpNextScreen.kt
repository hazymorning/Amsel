package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.QueueOption
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.PlayerLayerState
import io.github.hazymorning.amsel.ui.components.EmptyState
import io.github.hazymorning.amsel.ui.components.FailedState
import io.github.hazymorning.amsel.ui.components.LoadAhead
import io.github.hazymorning.amsel.ui.components.MaterialScreen
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.ScrollEdges
import io.github.hazymorning.amsel.ui.components.fadingEdges
import io.github.hazymorning.amsel.ui.components.moved
import io.github.hazymorning.amsel.ui.components.rememberReorderState
import io.github.hazymorning.amsel.ui.components.reorderable
import io.github.hazymorning.amsel.ui.components.rowBand
import io.github.hazymorning.amsel.ui.components.rowGrowth
import io.github.hazymorning.amsel.ui.layerDrag
import io.github.hazymorning.amsel.ui.model.ActionsContext
import io.github.hazymorning.amsel.ui.model.QueueItemUi
import io.github.hazymorning.amsel.ui.rememberRetry
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun UpNextScreen(
    state: UpNextUiState,
    onClose: () -> Unit,
    onPlay: (itemId: String) -> Unit,
    onMove: (itemId: String, toIndex: Int) -> Unit,
    onRemove: (itemId: String) -> Unit,
    onMore: (QueueItemUi) -> Unit,
    onRetry: () -> Unit,
    onLoadEarlier: () -> Unit,
    onLoadLater: () -> Unit,
    listScroll: NestedScrollConnection,
    modifier: Modifier = Modifier,
) {
    MaterialScreen(
        modifier.background(MaterialTheme.colorScheme.surface),
        narrow = true,
        bar = {
            PageTopBar(
                stringResource(R.string.player_up_next),
                onBack = onClose,
                backIcon = R.drawable.ic_collapse,
                backLabel = stringResource(R.string.close),
            )
        },
    ) { insets ->
        when {
            state.loading -> UpNextSkeleton(Modifier.padding(top = insets.calculateTopPadding()))

            state.failure != null -> FailedState(state.failure, onRetry, Modifier.fillMaxSize().padding(insets))

            state.isEmpty -> EmptyState(
                R.drawable.ic_queue,
                stringResource(R.string.player_up_next_empty),
                Modifier.fillMaxSize().padding(insets),
            )

            else -> QueueList(state, insets, onPlay, onMove, onRemove, onMore, onLoadEarlier, onLoadLater, listScroll)
        }
    }
}

private val BelowBar = Space.S2

@Composable
private fun QueueList(
    state: UpNextUiState,
    insets: PaddingValues,
    onPlay: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onRemove: (String) -> Unit,
    onMore: (QueueItemUi) -> Unit,
    onLoadEarlier: () -> Unit,
    onLoadLater: () -> Unit,
    listScroll: NestedScrollConnection,
) {
    val items = remember(state.items) { mutableStateOf(state.items) }
    var order by items
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex)
    ScrollEdges(list)
    LoadAhead(list, onNearEnd = onLoadLater, onNearStart = onLoadEarlier)
    val reorder = rememberReorderState(list, items, { it.id }, movable = { it >= state.firstEditable }) { item, to ->
        onMove(item.id, to)
    }
    val remove = { item: QueueItemUi ->
        order = order.filterNot { it.id == item.id }
        onRemove(item.id)
    }
    val move = { from: Int, to: Int ->
        val id = order[from].id
        order = order.moved(from, to)
        onMove(id, to)
    }
    val playingIndex = order.indexOfFirst { it.isCurrent }
    val top = insets.calculateTopPadding() + BelowBar
    val bars = insets.calculateBottomPadding() + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val row = rowBand(RowLead.Cover, twoLines = true) + rowGrowth(RowLead.Cover, twoLines = true)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val ahead = order.size - playingIndex.coerceAtLeast(0)
        val bottom = max(bars, maxHeight - top - row * ahead)
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = top, bottom = bottom),
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(listScroll)
                .fadingEdges(list),
        ) {
            itemsIndexed(order, key = { _, item -> item.id }, contentType = { _, _ -> "queue-item" }) { index, item ->
                val threshold = SwipeToDismissBoxDefaults.positionalThreshold
                val dismiss = remember(item.id) { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
                SwipeToDismissBox(
                    state = dismiss,
                    modifier = Modifier.reorderable(this, reorder, item.id),
                    gesturesEnabled = index >= state.firstEditable && reorder.draggingKey != item.id,
                    onDismiss = { remove(item) },
                    backgroundContent = { RemoveBackground(dismiss.dismissDirection) },
                ) {
                    val played = index < playingIndex
                    QueueRow(
                        item = item,
                        played = played,
                        lifted = reorder.isLifted(item.id),
                        reorder = if (index < state.firstEditable) null else reorder,
                        actions = rowActions(
                            index,
                            editable = state.firstEditable..order.lastIndex,
                            move = { move(index, it) },
                            remove = { remove(item) },
                        ),
                        onClick = { onPlay(item.id) },
                        // A DJ break's only action is removal, which ends once the speaker holds it.
                        onMore = { onMore(item) }.takeIf { !item.track.djBreak || index >= state.firstEditable },
                    )
                }
            }
        }
    }
}

@Composable
fun UpNextRoute(queueId: String, onClose: () -> Unit, layer: PlayerLayerState) {
    val graph = LocalContext.current.graph
    val actions = LocalAppActions.current
    val vm = viewModel(rememberViewModelStoreOwner(), key = "upnext-$queueId") {
        UpNextViewModel(
            queueId,
            graph.data.session.api,
            graph.data.speakers,
            graph.data.session.state,
            graph.mapper,
            graph.messages,
            graph.scope,
            beforePlay = graph.playback::beforePlayOn,
            sheetEdits = graph.actions.upNextEdits,
            queueNext = { uri -> graph.playback.play(listOf(uri), option = QueueOption.Next) },
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    UpNextScreen(
        state = state,
        onClose = onClose,
        onPlay = vm::play,
        onMove = vm::move,
        onRemove = vm::remove,
        onMore = { item ->
            // A song the speaker already holds stays put: its sheet offers it again instead.
            val editable = state.items.indexOf(item) >= state.firstEditable
            val context = if (editable) ActionsContext.UpNext else ActionsContext.Library
            actions.more(ActionTarget.Track(item.track, context, queueItemId = item.id.takeIf { editable }))
        },
        onRetry = rememberRetry(vm::reload),
        onLoadEarlier = vm::loadEarlier,
        onLoadLater = vm::loadLater,
        listScroll = layer.nestedScroll,
        modifier = Modifier.layerDrag(layer),
    )
}
