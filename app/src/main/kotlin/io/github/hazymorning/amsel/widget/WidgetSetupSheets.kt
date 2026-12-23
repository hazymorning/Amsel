package io.github.hazymorning.amsel.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.ChoiceSheet

sealed interface WidgetSheet : java.io.Serializable {
    data object Speaker : WidgetSheet

    data object Style : WidgetSheet

    data object Cells : WidgetSheet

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
    ChoiceSheet(
        stringResource(SlotNames[slot]),
        WidgetButton.entries,
        current?.button,
        label = { stringResource(it.label) },
        onPick = onChoose,
        note = { note(it, current, volumeLimit) },
        glyph = { it.glyph },
    )
}

@Composable
internal fun SpeakerChoices(current: String?, speakers: List<WidgetSpeaker>, onChoose: (String?) -> Unit) {
    val names = speakers.associate { it.id to it.name }
    ChoiceSheet(
        stringResource(R.string.speaker),
        listOf(null) + names.keys,
        current,
        label = { names[it] ?: stringResource(R.string.widget_speaker_amsel) },
        onPick = onChoose,
    )
}

@Composable
internal fun StyleChoices(current: WidgetStyle, onChoose: (WidgetStyle) -> Unit) = ChoiceSheet(
    stringResource(R.string.widget_style),
    WidgetStyle.entries,
    current,
    label = { stringResource(it.label) },
    onPick = onChoose,
    note = { stringResource(it.note) },
)

@Composable
internal fun CellsChoices(current: WidgetCells, onChoose: (WidgetCells) -> Unit) = ChoiceSheet(
    stringResource(R.string.widget_cells),
    WidgetCells.entries,
    current,
    label = { stringResource(it.label) },
    onPick = onChoose,
    note = { stringResource(it.note) },
)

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
internal fun slotTitle(slot: WidgetSlot): String {
    val item = slot.item?.takeIf { slot.button == WidgetButton.PlayItem } ?: return stringResource(slot.button.label)
    return stringResource(R.string.widget_play_item, item.title)
}
