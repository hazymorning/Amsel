package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.ui.components.ActionRow
import io.github.hazymorning.amsel.ui.components.ChoiceRow
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.SheetQuestion
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.components.sheetScroll
import io.github.hazymorning.amsel.ui.model.SpokenWord
import io.github.hazymorning.amsel.ui.theme.AmselSheet
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.spaced
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

// Opens with the [current] choice scrolled to the middle, so one far down never opens at the edge. After Home's own
// options, the [rows] the music services offer, a group for each service; [currentRow] stays listed when no longer
// offered.
@Composable
internal fun WhatSheetContent(
    current: SectionOption,
    spoken: SpokenWord,
    rows: List<RecommendationRow> = emptyList(),
    currentRow: RecommendationRow? = null,
    onRow: (RecommendationRow) -> Unit = {},
    onSelect: (SectionOption) -> Unit,
) {
    val scroll = rememberScrollState()
    val chosenMiddle = remember { mutableIntStateOf(UNPLACED) }
    // The sheet's own height: the scroll reaches above it for the title's accents.
    val shown = remember { mutableIntStateOf(UNPLACED) }
    LaunchedEffect(Unit) {
        val (middle, height) = snapshotFlow { chosenMiddle.intValue to shown.intValue }
            .first { (middle, height) -> middle != UNPLACED && height != UNPLACED }
        scroll.scrollTo(middle - height / 2)
    }
    val between = with(LocalDensity.current) { spaced(Space.Group) }
    val groups = remember(current, spoken) {
        WhatGroups.map { group -> group.filter { it == current || it.isOffered(spoken) } }.filter { it.isNotEmpty() }
    }
    val rowGroups = remember(rows, currentRow) {
        val gone = currentRow?.takeIf { row -> rows.none { it.key == row.key } }
        val listed = listOfNotNull(gone) + rows
        listed.groupBy { it.provider }.values.toList()
    }
    val placed = Modifier.onPlaced {
        chosenMiddle.intValue = (it.positionInParent().y + it.size.height / 2f).roundToInt()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { shown.intValue = it.height }
            .sheetScroll(scroll, end = sheetEnd(RowLead.None, twoLines = false))
            .selectableGroup(),
    ) {
        SheetHeader(stringResource(R.string.home_edit_what))
        Spacer(Modifier.height(Space.HeaderToRows))
        groups.forEachIndexed { index, group ->
            if (index > 0) Spacer(Modifier.height(between))
            group.forEach { option ->
                val chosen = option == current
                ChoiceRow(stringResource(option.choice), chosen, { onSelect(option) }, if (chosen) placed else Modifier)
            }
        }
        rowGroups.forEach { group ->
            Spacer(Modifier.height(between))
            group.forEach { row ->
                val chosen = row.key == currentRow?.key
                ChoiceRow(row.name, chosen, { onRow(row) }, if (chosen) placed else Modifier)
            }
        }
    }
}

private const val UNPLACED = -1

// Cards only for a section of books or episodes, as anything else would leave their foot empty.
@Composable
internal fun HowSheetContent(current: SectionLayout, offersCards: Boolean, onSelect: (SectionLayout) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .sheetScroll(end = sheetEnd(RowLead.None, twoLines = false))
            .selectableGroup(),
    ) {
        SheetHeader(stringResource(R.string.home_edit_how))
        Spacer(Modifier.height(Space.HeaderToRows))
        SectionLayout.entries.filter { it != SectionLayout.Cards || offersCards }.forEach { layout ->
            ChoiceRow(stringResource(layout.label), selected = layout == current, onClick = { onSelect(layout) })
        }
    }
}

// No move action: a section moves by long-press and drag, or by TalkBack's custom actions.
@Composable
internal fun SectionActionsSheetContent(
    title: String,
    titled: Boolean,
    onTitled: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = sheetEnd(RowLead.Glyph, twoLines = false))) {
        SheetHeader(title)
        Spacer(Modifier.height(Space.HeaderToRows))
        ActionRow(
            if (titled) R.drawable.ic_title_off else R.drawable.ic_title,
            stringResource(if (titled) R.string.home_hide_title else R.string.home_show_title),
            onClick = { onTitled(!titled) },
        )
        ActionRow(R.drawable.ic_remove, stringResource(R.string.remove), onRemove)
    }
}

@Composable
internal fun EditSheets(
    open: Pair<EditSheet, String>?,
    sections: List<SectionUi>,
    editor: HomeEditor,
    onClose: () -> Unit,
    spoken: SpokenWord,
    rows: List<RecommendationRow>,
) {
    val (kind, id) = open ?: return
    if (kind == EditSheet.Reset) {
        AmselSheet(onDismiss = onClose) {
            SheetQuestion(
                title = stringResource(R.string.home_reset),
                question = stringResource(R.string.home_reset_question),
                primary = stringResource(R.string.home_reset_do),
                onPrimary = { close { editor.reset() } },
                secondary = stringResource(R.string.player_confirm_cancel),
                onSecondary = { close() },
            )
        }
        return
    }
    val section = sections.firstOrNull { it.id == id } ?: return
    AmselSheet(onDismiss = onClose) {
        // A choice applies at once, under the sheet as it slides away.
        fun done(change: () -> Unit) {
            change()
            close()
        }
        when (kind) {
            EditSheet.What -> WhatSheetContent(
                section.option,
                spoken,
                rows,
                section.row,
                onRow = { done { editor.setRow(id, it) } },
                onSelect = { done { editor.setOption(id, it) } },
            )

            EditSheet.How -> HowSheetContent(section.layout, section.offersCards) { done { editor.setLayout(id, it) } }

            EditSheet.Actions -> SectionActionsSheetContent(
                title = section.heading(),
                titled = section.titled,
                onTitled = { done { editor.setTitled(id, it) } },
                onRemove = { done { editor.remove(id) } },
            )
        }
    }
}

internal enum class EditSheet { What, How, Actions, Reset }
