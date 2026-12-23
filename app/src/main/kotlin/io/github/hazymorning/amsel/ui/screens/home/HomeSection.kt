package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.ui.components.ReorderState
import io.github.hazymorning.amsel.ui.components.SearchEntry
import io.github.hazymorning.amsel.ui.components.SectionHeader
import io.github.hazymorning.amsel.ui.components.holdToReorder
import io.github.hazymorning.amsel.ui.components.overhang
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.displayName
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.spaced

@Composable
internal fun Section(
    section: SectionUi,
    first: Boolean,
    actions: HomeActions,
    itemActions: List<CustomAccessibilityAction>,
    modifier: Modifier,
) {
    Column(modifier) {
        if (section.titled) {
            SectionHeader(
                section.heading(),
                Modifier.semantics { customActions = itemActions },
                onSeeAll = { actions.seeAll(section) }.takeIf { section.more },
                above = if (first) null else 0.dp,
                below = contentGap(section.layout),
                onLongClick = { actions.setEditing(true) },
                longClickLabel = stringResource(R.string.home_edit),
            )
        } else if (!first) {
            Spacer(Modifier.height(with(LocalDensity.current) { spaced(Space.S8) }))
        }
        SectionBody(section, actions, actions.search, itemActions)
    }
}

@Composable
internal fun EditedSection(
    section: SectionUi,
    first: Boolean,
    actions: HomeActions,
    reorder: ReorderState,
    moves: List<CustomAccessibilityAction>,
    home: DragScrollArea,
    renaming: Boolean,
    onRenaming: (Boolean) -> Unit,
    onSheet: (EditSheet) -> Unit,
    modifier: Modifier,
) {
    val band = MaterialTheme.colorScheme.surfaceContainerLow
    val lifted = reorder.isLifted(section.id)
    Column(modifier) {
        if (!first) Spacer(Modifier.height(with(LocalDensity.current) { spaced(Space.SectionToHeader) }))
        Column(
            Modifier
                .overhang(top = Space.BandText, bottom = Space.BandText)
                .then(if (lifted) Modifier.clip(SectionRowShape).background(band, SectionRowShape) else Modifier)
                .padding(vertical = Space.BandText),
        ) {
            Column(Modifier.holdToReorder(reorder, section.id, enabled = !renaming)) {
                SectionTitleLine(
                    section.heading(),
                    section.titled,
                    renaming,
                    onRenaming,
                    onRename = { actions.edit { setTitle(section.id, it) } },
                    moves,
                    onMore = { onSheet(EditSheet.Actions) },
                )
                Spacer(Modifier.height(Space.Group))
                SectionSentence(section, onOption = {
                    onSheet(EditSheet.Option)
                }, onLayout = { onSheet(EditSheet.Layout) })
            }
            if (section.isEmpty) {
                Spacer(Modifier.height(Space.Sibling))
                EmptySectionNote(section.option)
            } else {
                Spacer(Modifier.height(contentGap(section.layout)))
                if (section.option == SectionOption.Pinned && !section.loading) {
                    PinArrangement(
                        section,
                        onOpen = { actions.open(it, section.items) },
                        onArrange = { actions.edit { arrangePins(section.id, it) } },
                        home,
                    )
                } else {
                    SectionBody(section, actions, onSearch = {}, itemActions = emptyList())
                }
            }
        }
    }
}

@Composable
private fun SectionBody(
    section: SectionUi,
    actions: HomeActions,
    onSearch: () -> Unit,
    itemActions: List<CustomAccessibilityAction>,
) {
    if (section.option == SectionOption.Search) {
        SearchEntry(stringResource(R.string.search_placeholder), stringResource(R.string.search), onSearch)
    } else if (section.loading) {
        SectionSkeleton(section)
    } else {
        SectionContent(
            section,
            onOpen = { actions.open(it, section.items) },
            onMore = actions.more,
            onResume = actions.resume,
            itemActions = itemActions,
        )
    }
}

private object SectionRowShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val inset = with(density) { (Keyline.Margin - Space.BandText).toPx() }
        val band = Shapes.Tile.createOutline(Size(size.width - inset * 2, size.height), layoutDirection, density)
        return Outline.Generic(
            Path().apply {
                addOutline(band)
                translate(Offset(inset, 0f))
            },
        )
    }
}

@Composable
internal fun SectionUi.heading(): String {
    val words = title ?: row?.name ?: stringResource(sectionTitle(option, fallback))
    return heardOn?.takeIf { title == null }?.let { words + DOT_SEPARATOR + it.displayName() } ?: words
}
