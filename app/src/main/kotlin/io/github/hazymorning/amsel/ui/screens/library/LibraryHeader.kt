package io.github.hazymorning.amsel.ui.screens.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.components.ChipRowState
import io.github.hazymorning.amsel.ui.components.ChoiceChipRow
import io.github.hazymorning.amsel.ui.components.TabHeader
import io.github.hazymorning.amsel.ui.components.TextAction
import io.github.hazymorning.amsel.ui.components.baselineFrame
import io.github.hazymorning.amsel.ui.components.tick
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.capHeight
import io.github.hazymorning.amsel.ui.theme.spaced

@Composable
internal fun LibraryHeader(
    state: LibraryUiState,
    onSelectKind: (LibraryKind) -> Unit,
    onSort: (LibrarySort) -> Unit,
    chips: ChipRowState,
    onTitleHeight: (Int) -> Unit,
) {
    Column {
        TabHeader(
            stringResource(if (state.single) state.kind.label else PlaybackR.string.library),
            Modifier.onSizeChanged { onTitleHeight(it.height) },
            below = if (state.single) 0.dp else with(LocalDensity.current) { spaced(TitleToTabs) },
        )
        when {
            state.single -> Unit
            state.kinds == null -> KindChipsPlaceholder(state.kind)
            else -> KindChips(state.kinds, state.kind, onSelectKind, chips)
        }
        if (state.sortable) SortWords(state.sort, onSort)
    }
}

@Composable
private fun KindChips(
    kinds: List<LibraryKind>,
    selected: LibraryKind,
    onSelect: (LibraryKind) -> Unit,
    state: ChipRowState,
) = ChoiceChipRow(kinds, selected, onSelect, label = { stringResource(it.label) }, state = state)

@Composable
private fun KindChipsPlaceholder(selected: LibraryKind) = ChoiceChipRow(
    LibraryKind.AlwaysHeld,
    selected,
    onSelect = {},
    label = { stringResource(it.label) },
    modifier = Modifier.alpha(0f).clearAndSetSemantics {},
)

@Composable
private fun SortWords(sort: LibrarySort, onSort: (LibrarySort) -> Unit) {
    val style = MaterialTheme.typography.bodyMedium
    val label = stringResource(sort.label)
    val haptics = LocalHapticFeedback.current
    val top = with(LocalDensity.current) { spaced(TabsToSort) + capHeight(style) }
    Box(Modifier.fillMaxWidth().padding(horizontal = Keyline.Margin).baselineFrame(top, bottom = 0.dp)) {
        TextAction(
            label + ARROW,
            onClick = {
                haptics.tick()
                onSort(sort.next())
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            contentDescription = stringResource(R.string.library_sort_description, label),
            style = style,
        )
    }
}

private const val ARROW = " ↓"

private fun LibrarySort.next(): LibrarySort = LibrarySort.entries[(ordinal + 1) % LibrarySort.entries.size]

@get:StringRes
private val LibrarySort.label: Int
    get() = when (this) {
        LibrarySort.RecentlyPlayed -> R.string.library_sort_recently_played
        LibrarySort.RecentlyAdded -> R.string.library_sort_recently_added
        LibrarySort.AToZ -> R.string.library_sort_a_to_z
    }

private val TitleToTabs = 20.dp
private val TabsToSort = 20.dp
