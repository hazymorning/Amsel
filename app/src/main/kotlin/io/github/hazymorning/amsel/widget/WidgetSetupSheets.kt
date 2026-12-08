package io.github.hazymorning.amsel.widget

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.AlignedGlyph
import io.github.hazymorning.amsel.ui.components.ChoiceRow
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.theme.Space

sealed interface WidgetSheet : java.io.Serializable {
    data object Speaker : WidgetSheet

    data object Style : WidgetSheet

    data object Cells : WidgetSheet

    /** [slot] one past the last adds a button. */
    data class Button(val slot: Int) : WidgetSheet
}

private val SlotNames = listOf(
    R.string.widget_slot_1,
    R.string.widget_slot_2,
    R.string.widget_slot_3,
    R.string.widget_slot_4,
    R.string.widget_slot_5,
    R.string.widget_slot_6,
    R.string.widget_slot_7,
    R.string.widget_slot_8,
)

@Composable
internal fun ButtonChoices(slot: Int, current: WidgetSlot?, volumeLimit: Int, onChoose: (WidgetButton) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = sheetEnd(RowLead.Glyph, twoLines = true)),
    ) {
        SheetHeader(stringResource(SlotNames[slot.coerceIn(SlotNames.indices)]))
        Spacer(Modifier.height(Space.HeaderToRows))
        Column(Modifier.selectableGroup()) {
            WidgetButton.entries.forEach { button ->
                ListRow(
                    title = stringResource(button.label),
                    subtitle = note(button, current, volumeLimit),
                    lead = RowLead.Glyph,
                    leading = { AlignedGlyph(button.glyph, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    selected = current?.button == button,
                    role = Role.RadioButton,
                    titleLines = 2,
                    subtitleLines = 2,
                    onClick = { onChoose(button) },
                )
            }
        }
    }
}

@Composable
internal fun SpeakerChoices(current: String?, speakers: List<WidgetSpeaker>, onChoose: (String?) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = sheetEnd(RowLead.None, twoLines = false)),
    ) {
        SheetHeader(stringResource(R.string.widget_speaker))
        Spacer(Modifier.height(Space.HeaderToRows))
        Column(Modifier.selectableGroup()) {
            ChoiceRow(stringResource(R.string.widget_speaker_amsel), selected = current == null, onClick = {
                onChoose(null)
            })
            speakers.forEach { speaker ->
                ChoiceRow(speaker.name, selected = current == speaker.id, onClick = { onChoose(speaker.id) })
            }
        }
    }
}

@Composable
internal fun StyleChoices(current: WidgetStyle, onChoose: (WidgetStyle) -> Unit) = DescribedChoices(
    stringResource(R.string.widget_style),
    WidgetStyle.entries,
    current,
    label = { stringResource(it.label) },
    note = {
        stringResource(
            when (it) {
                WidgetStyle.Cover -> R.string.widget_look_cover_note
                WidgetStyle.Art -> R.string.widget_look_art_note
                WidgetStyle.Smoked -> R.string.widget_look_smoked_note
                WidgetStyle.Frosted -> R.string.widget_look_frosted_note
                WidgetStyle.Plain -> R.string.widget_look_plain_note
                WidgetStyle.Clear -> R.string.widget_look_clear_note
            },
        )
    },
    onChoose = onChoose,
)

@Composable
internal fun CellsChoices(current: WidgetCells, onChoose: (WidgetCells) -> Unit) = DescribedChoices(
    stringResource(R.string.widget_cells),
    WidgetCells.entries,
    current,
    label = { stringResource(it.label) },
    note = {
        stringResource(
            when (it) {
                WidgetCells.Play -> R.string.widget_cells_play_note
                WidgetCells.All -> R.string.widget_cells_all_note
                WidgetCells.None -> R.string.widget_cells_none_note
            },
        )
    },
    onChoose = onChoose,
)

@Composable
private fun <T> DescribedChoices(
    title: String,
    values: List<T>,
    current: T,
    label: @Composable (T) -> String,
    note: @Composable (T) -> String,
    onChoose: (T) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = sheetEnd(RowLead.None, twoLines = true)),
    ) {
        SheetHeader(title)
        Spacer(Modifier.height(Space.HeaderToRows))
        Column(Modifier.selectableGroup()) {
            values.forEach { value ->
                ListRow(
                    title = label(value),
                    subtitle = note(value),
                    selected = current == value,
                    role = Role.RadioButton,
                    titleLines = 2,
                    subtitleLines = 2,
                    onClick = { onChoose(value) },
                )
            }
        }
    }
}

@Composable
private fun note(button: WidgetButton, current: WidgetSlot?, volumeLimit: Int): String? = when (button) {
    WidgetButton.Next -> stringResource(R.string.widget_next_note)

    WidgetButton.Previous -> stringResource(R.string.widget_previous_note)

    WidgetButton.Louder -> volumeLimit.takeIf { it > 0 }?.let {
        stringResource(R.string.widget_louder_note, stringResource(R.string.player_volume_percent, it))
    }

    WidgetButton.Speakers -> stringResource(R.string.widget_speakers_note)

    WidgetButton.UpNext -> stringResource(R.string.widget_up_next_note)

    WidgetButton.Group -> stringResource(R.string.widget_group_note)

    WidgetButton.ContinueListening -> stringResource(R.string.widget_continue_note)

    WidgetButton.PlayItem -> current?.item?.title ?: stringResource(R.string.widget_something_note)

    else -> null
}

@Composable
internal fun slotTitle(slot: WidgetSlot): String = slot.item?.takeIf {
    slot.button == WidgetButton.PlayItem
}?.let { stringResource(R.string.widget_play_item, it.title) }
    ?: stringResource(slot.button.label)

internal val WidgetStyle.label: Int
    get() = when (this) {
        WidgetStyle.Cover -> R.string.widget_look_cover
        WidgetStyle.Art -> R.string.widget_look_art
        WidgetStyle.Smoked -> R.string.widget_look_smoked
        WidgetStyle.Frosted -> R.string.widget_look_frosted
        WidgetStyle.Plain -> R.string.widget_look_plain
        WidgetStyle.Clear -> R.string.widget_look_clear
    }
