package io.github.hazymorning.amsel.ui.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.EmptyState
import io.github.hazymorning.amsel.ui.components.MediaRow
import io.github.hazymorning.amsel.ui.components.MediaTile
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.TileGrid
import io.github.hazymorning.amsel.ui.components.overhang
import io.github.hazymorning.amsel.ui.components.plus
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.rowGlyphTop
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.secondLine
import io.github.hazymorning.amsel.ui.model.twoLines
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space

internal fun LazyListScope.header(header: @Composable () -> Unit) {
    item(key = "header", contentType = "header") {
        Column {
            header()
            Spacer(Modifier.height(SortToList - rowGlyphTop(RowLead.Cover, twoLines = true)))
        }
    }
}

internal fun LazyGridScope.header(header: @Composable () -> Unit) {
    item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
        Box(Modifier.overhang(start = Keyline.Margin, end = Keyline.Margin, bottom = Space.TileRows - SortToList)) {
            header()
        }
    }
}

@Composable
internal fun RowList(
    state: LibraryUiState,
    listState: LazyListState,
    insets: PaddingValues,
    onOpen: (MediaUi) -> Unit,
    onMore: (MediaUi) -> Unit,
    modifier: Modifier,
    itemModifier: Modifier,
    header: @Composable () -> Unit,
) {
    val twoLines = remember(state.items) { state.items.twoLines() }
    LazyColumn(
        modifier,
        state = listState,
        contentPadding = insets.plus(bottom = Space.ListEnd - rowGlyphBottom(RowLead.Cover, twoLines = true)),
    ) {
        header(header)
        items(state.items, key = { it.key }, contentType = { "row" }) { item ->
            MediaRow(
                item,
                onClick = { onOpen(item) },
                onMore = { onMore(item) },
                itemModifier,
                playing = item.key in state.playing,
                subtitle = if (twoLines) item.secondLine() else null,
            )
        }
    }
}

@Composable
internal fun CoverGrid(
    state: LibraryUiState,
    gridState: LazyGridState,
    insets: PaddingValues,
    onOpen: (MediaUi) -> Unit,
    onMore: (MediaUi) -> Unit,
    modifier: Modifier,
    itemModifier: Modifier,
    header: @Composable () -> Unit,
) {
    val twoLines = remember(state.items) { state.items.twoLines() }
    TileGrid(insets.plus(bottom = Space.ListEnd), modifier, gridState) {
        header(header)
        items(state.items, key = { it.key }, contentType = { "tile" }) { item ->
            MediaTile(
                item,
                onClick = { onOpen(item) },
                onMore = { onMore(item) },
                itemModifier,
                twoLines = twoLines,
                playing = item.key in state.playing,
            )
        }
    }
}

/** Can be pulled like a list: right after adding music is when a refresh is wanted. */
@Composable
internal fun KindEmptyState(
    kind: LibraryKind,
    insets: PaddingValues,
    onOpenWebUi: () -> Unit,
    modifier: Modifier,
    messageModifier: Modifier,
    header: @Composable () -> Unit,
) {
    val adds = kind != LibraryKind.Playlists && kind != LibraryKind.Downloads
    BoxWithConstraints(modifier) {
        Column(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().height(maxHeight).padding(insets)) {
            header()
            EmptyState(
                kind.icon,
                stringResource(kind.whenEmpty),
                Modifier.fillMaxWidth().weight(1f),
                actionLabel = if (adds) stringResource(R.string.add_music) else null,
                onAction = onOpenWebUi,
                messageModifier = messageModifier,
            )
        }
    }
}

internal val SortToList = Space.LabelToContent
