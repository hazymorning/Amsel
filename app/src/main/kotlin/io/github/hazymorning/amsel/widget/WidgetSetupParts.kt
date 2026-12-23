package io.github.hazymorning.amsel.widget

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.DragHandle
import io.github.hazymorning.amsel.ui.components.IconAction
import io.github.hazymorning.amsel.ui.components.ReorderState
import io.github.hazymorning.amsel.ui.components.accessibilityAction
import io.github.hazymorning.amsel.ui.components.holdToReorder
import io.github.hazymorning.amsel.ui.components.moveActions
import io.github.hazymorning.amsel.ui.components.moved
import io.github.hazymorning.amsel.ui.components.reorderable
import io.github.hazymorning.amsel.ui.screens.settings.BetweenRows
import io.github.hazymorning.amsel.ui.screens.settings.SettingRow
import io.github.hazymorning.amsel.ui.screens.settings.ToggleRow
import io.github.hazymorning.amsel.ui.screens.settings.blockShape

@Immutable
internal sealed interface WidgetPart {
    val key: String

    data object Words : WidgetPart {
        override val key = "words"
    }

    data class Button(val place: Int, override val key: String) : WidgetPart
}

internal fun widgetParts(slots: List<WidgetSlot>, at: WidgetWordsPosition): List<WidgetPart> {
    val seen = mutableMapOf<WidgetSlot, Int>()
    val buttons = slots.mapIndexed { place, slot ->
        val same = seen.getOrDefault(slot, 0)
        seen[slot] = same + 1
        WidgetPart.Button(place, "${slot.button.id} ${slot.item?.uri.orEmpty()} $same")
    }
    return if (at == WidgetWordsPosition.After) buttons + WidgetPart.Words else listOf(WidgetPart.Words) + buttons
}

internal fun wordsPositionAt(index: Int, parts: Int): WidgetWordsPosition =
    if (index < parts / 2f) WidgetWordsPosition.Before else WidgetWordsPosition.After

internal fun List<WidgetPart>.buttonPlaces(): List<Int> = filterIsInstance<WidgetPart.Button>().map { it.place }

internal fun LazyListScope.partRows(
    state: WidgetSetupUiState,
    parts: List<WidgetPart>,
    reorder: ReorderState,
    actions: WidgetSetupActions,
    onButton: (Int) -> Unit,
) {
    val slots = state.setup.slots
    val adding = slots.size < MAX_BUTTONS
    val places = parts.buttonPlaces()
    itemsIndexed(parts, key = { _, part -> part.key }) { index, part ->
        val shape = blockShape(first = index == 0, last = index == parts.lastIndex && !adding)
        Column(Modifier.reorderable(this, reorder, part.key)) {
            if (index > 0) Spacer(Modifier.height(BetweenRows))
            when (part) {
                WidgetPart.Words -> WordsRow(state.setup, first = index == 0, shape, reorder, actions)

                is WidgetPart.Button -> {
                    val at = places.indexOf(part.place)
                    val moves = moveActions(at, places.indices) { actions.reorder(places.moved(at, it)) }
                    ButtonRow(state, part, shape, reorder, moves, actions::remove, onButton)
                }
            }
        }
    }
    if (adding) {
        item(key = ADD) {
            Column {
                Spacer(Modifier.height(BetweenRows))
                SettingRow(
                    stringResource(R.string.widget_add_button),
                    blockShape(first = false, last = true),
                    glyph = R.drawable.ic_add,
                    onClick = { onButton(slots.size) },
                )
            }
        }
    }
}

@Composable
private fun WordsRow(
    setup: WidgetSetup,
    first: Boolean,
    shape: Shape,
    reorder: ReorderState,
    actions: WidgetSetupActions,
) {
    val alone = setup.slots.isEmpty()
    val move = accessibilityAction(stringResource(if (first) R.string.move_down else R.string.move_up)) {
        actions.moveWords(if (first) WidgetWordsPosition.After else WidgetWordsPosition.Before)
    }
    val key = WidgetPart.Words.key
    ToggleRow(
        stringResource(R.string.widget_words),
        setup.showsWords,
        shape,
        Modifier
            .holdToReorder(reorder, key, enabled = !alone)
            .semantics { customActions = if (alone) emptyList() else listOf(move) },
        held = stringResource(R.string.widget_words_stay).takeIf { setup.showsWords && alone },
        glyph = R.drawable.ic_track,
        handle = if (alone) null else ({ DragHandle(reorder, key) }),
        onChange = actions::showWords,
    )
}

@Composable
private fun ButtonRow(
    state: WidgetSetupUiState,
    part: WidgetPart.Button,
    shape: Shape,
    reorder: ReorderState,
    moves: List<CustomAccessibilityAction>,
    onRemove: (Int) -> Unit,
    onClick: (Int) -> Unit,
) {
    val slots = state.setup.slots
    val slot = slots.getOrNull(part.place) ?: return
    val what = slotTitle(slot)
    SettingRow(
        what,
        shape,
        modifier = Modifier.holdToReorder(reorder, part.key).semantics { customActions = moves },
        subtitle = if (part.place in state.standing) null else stringResource(R.string.widget_larger),
        glyph = slot.button.glyph,
        onClick = { onClick(part.place) },
        trailing = {
            if (state.setup.showsWords || slots.size > 1) {
                IconAction(
                    R.drawable.ic_close,
                    stringResource(R.string.widget_remove_button, what),
                    onClick = { onRemove(part.place) },
                )
            }
            DragHandle(reorder, part.key)
        },
    )
}

private const val ADD = "add"
