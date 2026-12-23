package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.data.home.SectionSource
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.components.CardPlaceholder
import io.github.hazymorning.amsel.ui.components.MediaRow
import io.github.hazymorning.amsel.ui.components.MediaTile
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.RowPlaceholder
import io.github.hazymorning.amsel.ui.components.ShelfRow
import io.github.hazymorning.amsel.ui.components.TilePlaceholder
import io.github.hazymorning.amsel.ui.components.headerToRow
import io.github.hazymorning.amsel.ui.components.overhang
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.shelfTileWidth
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.twoLines
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.pageWidth
import io.github.hazymorning.amsel.ui.theme.spaced

@Composable
internal fun SectionContent(
    section: SectionUi,
    onOpen: (MediaUi) -> Unit,
    onMore: (MediaUi) -> Unit,
    onResume: (MediaUi) -> Unit,
    itemActions: List<CustomAccessibilityAction>,
) {
    val items = section.items
    val itemModifier = Modifier.semantics { customActions = itemActions }
    when (section.layout) {
        SectionLayout.Grid -> CardGrid(items.size) { index, card ->
            val item = items[index]
            key(item.key) {
                HomeCard(item, onClick = { onOpen(item) }, onMore = { onMore(item) }, itemModifier.then(card))
            }
        }

        SectionLayout.Small, SectionLayout.Row, SectionLayout.Big -> {
            val width = tileWidth(section.layout)
            ShelfRow(items, key = { it.key }, gap = tileGap(section.layout)) { item ->
                val lines = item.secondLines(timeLeft = section.inProgress)
                MediaTile(
                    item,
                    onClick = { onOpen(item) },
                    onMore = { onMore(item) },
                    itemModifier.width(width),
                    twoLines = section.option.twoLineCaptions,
                    subtitle = lines.first(),
                    shorterSubtitles = lines.drop(1),
                )
            }
        }

        SectionLayout.Cards -> ShelfRow(items, key = { it.key }) { item ->
            ListeningCard(
                item,
                onClick = { if (section.inProgress) onResume(item) else onOpen(item) },
                onMore = { onMore(item) },
                itemModifier,
                resumes = section.inProgress,
            )
        }

        SectionLayout.List -> Column(Modifier.overhang(bottom = rowGlyphBottom(RowLead.Cover, twoLines = true))) {
            val twoLines = items.twoLines() || (section.inProgress && items.any { it.listened != null })
            items.forEach { item ->
                key(item.key) {
                    val lines = item.secondLines(timeLeft = section.inProgress)
                    MediaRow(
                        item,
                        onClick = { onOpen(item) },
                        onMore = { onMore(item) },
                        itemModifier,
                        subtitle = if (twoLines) lines.first() else null,
                        shorterSubtitles = lines.drop(1),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SectionSkeleton(section: SectionUi) {
    when (section.layout) {
        SectionLayout.Grid -> CardGrid(SKELETON_CARDS) { _, card -> CardPlaceholder(card) }

        SectionLayout.Small, SectionLayout.Row, SectionLayout.Big -> SkeletonShelf(tileGap(section.layout)) {
            val tile = Modifier.width(tileWidth(section.layout))
            repeat(if (section.layout == SectionLayout.Small) SKELETON_SMALL_TILES else SKELETON_TILES) {
                TilePlaceholder(it, tile, section.option.twoLineCaptions)
            }
        }

        SectionLayout.Cards -> ListeningSkeleton()

        SectionLayout.List -> Column(Modifier.overhang(bottom = rowGlyphBottom(RowLead.Cover, twoLines = true))) {
            repeat(SKELETON_ROWS) { RowPlaceholder(it) }
        }
    }
}

// Artists and stations have no second line, and a playlist's would mostly repeat its owner. Decided by the option, so a
// skeleton is as tall as what replaces it.
internal val SectionOption.twoLineCaptions: Boolean
    get() = source !in OneLineSources

private val OneLineSources = setOf(SectionSource.Artists, SectionSource.Radio, SectionSource.Playlists)

@Composable
internal fun contentGap(layout: SectionLayout): Dp = if (layout == SectionLayout.List) {
    headerToRow(RowLead.Cover, twoLines = true) + Space.S2
} else {
    with(LocalDensity.current) { spaced(Space.Group) }
}

@Composable
internal fun EmptySectionNote(option: SectionOption) {
    AlignedText(
        stringResource(
            if (option == SectionOption.Pinned) R.string.home_section_empty_pinned else R.string.home_section_empty,
        ),
        Modifier.fillMaxWidth().padding(horizontal = Keyline.Margin),
    )
}

@Composable
internal fun SkeletonShelf(gap: Dp, content: @Composable RowScope.() -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState(), enabled = false)
        .padding(horizontal = Keyline.Margin),
    horizontalArrangement = Arrangement.spacedBy(gap),
    content = content,
)

@Composable
internal fun tileWidth(layout: SectionLayout): Dp = when (layout) {
    SectionLayout.Small -> smallTileWidth()
    SectionLayout.Big -> bigTileWidth()
    else -> shelfTileWidth()
}

internal fun tileGap(layout: SectionLayout): Dp = if (layout == SectionLayout.Small) Space.SmallTiles else Space.Tiles

@Composable
internal fun bigTileWidth(): Dp {
    val screen = pageWidth()
    return min(max(Sizes.bigTile(screen), shelfTileWidth()), screen - Keyline.Margin * 2)
}

@Composable
internal fun smallTileWidth(): Dp {
    val em = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.toDp() }
    val small = max(Sizes.smallTile(pageWidth()), em * SMALL_CAPTION_EMS)
    return min(small, shelfTileWidth())
}

private const val SMALL_CAPTION_EMS = 6

private const val SKELETON_CARDS = 4
private const val SKELETON_TILES = 3
private const val SKELETON_SMALL_TILES = 4
private const val SKELETON_ROWS = 3
