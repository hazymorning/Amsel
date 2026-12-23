package io.github.hazymorning.amsel.ui.screens.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.RowPlaceholder
import io.github.hazymorning.amsel.ui.components.TileGrid
import io.github.hazymorning.amsel.ui.components.TilePlaceholder

private const val SKELETON_ROWS = 12

@Composable
internal fun LibrarySkeleton(
    kind: LibraryKind,
    insets: PaddingValues,
    placeholders: Boolean,
    header: @Composable () -> Unit,
) {
    val loading = stringResource(R.string.library_loading)
    fun announced(i: Int) = Modifier.clearAndSetSemantics { if (i == 0) contentDescription = loading }
    val count = if (placeholders) SKELETON_ROWS else 0
    if (kind.covers) {
        TileGrid(insets, userScrollEnabled = false) {
            header(header)
            items(count, contentType = { "skeleton" }) { TilePlaceholder(it, announced(it)) }
        }
    } else {
        LazyColumn(contentPadding = PaddingValues(top = insets.calculateTopPadding()), userScrollEnabled = false) {
            header(header)
            items(count, contentType = { "skeleton" }) { RowPlaceholder(it, announced(it)) }
        }
    }
}
