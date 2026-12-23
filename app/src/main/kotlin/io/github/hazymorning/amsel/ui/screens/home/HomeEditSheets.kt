package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.ui.components.ActionRow
import io.github.hazymorning.amsel.ui.components.ChoiceSheet
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetColumn
import io.github.hazymorning.amsel.ui.components.SheetQuestion
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.model.SpokenWord
import io.github.hazymorning.amsel.ui.theme.AmselSheet

/** Cards only for a section of books or episodes, as anything else would leave their foot empty. */
@Composable
internal fun SectionLayoutSheetContent(
    current: SectionLayout,
    offersCards: Boolean,
    onSelect: (SectionLayout) -> Unit,
) {
    ChoiceSheet(
        stringResource(R.string.home_edit_how),
        SectionLayout.entries.filter { it != SectionLayout.Cards || offersCards },
        current,
        label = { stringResource(it.label) },
        onPick = onSelect,
    )
}

@Composable
internal fun SectionActionsSheetContent(
    title: String,
    titled: Boolean,
    onTitled: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onRename: () -> Unit,
) {
    SheetColumn(title, end = sheetEnd(RowLead.Glyph, twoLines = false)) {
        ActionRow(R.drawable.ic_edit, stringResource(R.string.home_edit_rename_action), onRename)
        ActionRow(
            if (titled) R.drawable.ic_title_off else R.drawable.ic_title,
            stringResource(if (titled) R.string.home_hide_title else R.string.home_show_title),
            onClick = { onTitled(!titled) },
        )
        ActionRow(R.drawable.ic_remove, stringResource(R.string.remove), onRemove)
    }
}

/** Without a section, [Option] adds one. */
internal enum class EditSheet { Option, Layout, Actions, Reset }

@Composable
internal fun EditSheets(
    sheet: EditSheet,
    section: SectionUi?,
    spoken: SpokenWord,
    rows: List<RecommendationRow>,
    onEdit: (HomeLayout.() -> HomeLayout) -> Unit,
    onRename: () -> Unit,
    onClose: () -> Unit,
) = AmselSheet(onDismiss = onClose) {
    val id = section?.id.orEmpty()
    fun done(change: HomeLayout.() -> HomeLayout) {
        onEdit(change)
        close()
    }
    when (sheet) {
        EditSheet.Option -> SectionOptionSheetContent(
            section?.option,
            spoken,
            rows,
            section?.row,
            title = stringResource(if (section == null) R.string.home_edit_add_section else R.string.home_edit_what),
            onRow = { row ->
                done { if (section == null) add(SectionOption.Recommendations, row) else setRow(id, row) }
            },
            onSelect = { option -> done { if (section == null) add(option) else setOption(id, option) } },
        )

        EditSheet.Layout -> if (section != null) {
            SectionLayoutSheetContent(section.layout, section.offersCards) { done { setLayout(id, it) } }
        }

        EditSheet.Actions -> if (section != null) {
            SectionActionsSheetContent(
                title = section.heading(),
                titled = section.titled,
                onTitled = { done { setTitled(id, it) } },
                onRemove = { done { remove(id) } },
                onRename = { close(onRename) },
            )
        }

        EditSheet.Reset -> SheetQuestion(
            title = stringResource(R.string.home_reset),
            question = stringResource(R.string.home_reset_question),
            primary = stringResource(R.string.home_reset_do),
            onPrimary = { close { onEdit(HomeLayout::reset) } },
            secondary = stringResource(R.string.player_confirm_cancel),
            onSecondary = { close() },
        )
    }
}
