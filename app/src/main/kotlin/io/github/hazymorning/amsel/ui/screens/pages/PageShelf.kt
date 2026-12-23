package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.amsel.ui.components.MediaTile
import io.github.hazymorning.amsel.ui.components.SectionHeader
import io.github.hazymorning.amsel.ui.components.ShelfRow
import io.github.hazymorning.amsel.ui.components.shelfTileWidth
import io.github.hazymorning.amsel.ui.model.MediaUi

internal fun LazyListScope.pageShelf(
    title: String,
    items: List<MediaUi>,
    above: Dp,
    onOpen: (MediaUi) -> Unit,
    onMore: (MediaUi) -> Unit,
    twoLines: Boolean = true,
) {
    if (items.isEmpty()) return
    item(key = "shelf_header") { SectionHeader(title, above = above) }
    item(key = "shelf") {
        val width = shelfTileWidth()
        ShelfRow(items, key = { it.key }) { item ->
            MediaTile(
                item,
                onClick = { onOpen(item) },
                onMore = { onMore(item) },
                modifier = Modifier.width(width),
                twoLines = twoLines,
            )
        }
    }
}
