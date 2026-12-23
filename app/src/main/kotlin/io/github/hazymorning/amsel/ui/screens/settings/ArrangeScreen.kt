package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.amsel.ui.components.DragHandle
import io.github.hazymorning.amsel.ui.components.MaterialScreen
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.ScrollEdges
import io.github.hazymorning.amsel.ui.components.holdToReorder
import io.github.hazymorning.amsel.ui.components.moveActions
import io.github.hazymorning.amsel.ui.components.moved
import io.github.hazymorning.amsel.ui.components.rememberReorderState
import io.github.hazymorning.amsel.ui.components.reorderable
import io.github.hazymorning.amsel.ui.navigation.Arrangeable
import io.github.hazymorning.amsel.ui.navigation.OrderedToggles

/**
 * [fixed] always stays and has no switch. With none fixed, the last row shown cannot be switched off; with [max] shown,
 * the others cannot be switched on.
 */
@Composable
internal fun <T : Arrangeable> ArrangeScreen(
    title: String,
    hint: String,
    arrangement: OrderedToggles<T>,
    fixed: T?,
    fixedLine: String,
    onChange: (OrderedToggles<T>) -> Unit,
    onBack: () -> Unit,
    max: Int = Int.MAX_VALUE,
    fullLine: String? = null,
    note: (T) -> String? = { null },
) {
    val haptics = LocalHapticFeedback.current
    val order = remember(arrangement.order) { mutableStateOf(arrangement.order) }
    val list = rememberLazyListState()
    val reorder = rememberReorderState(list, order, { it.id }) { _, _ ->
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        onChange(arrangement.copy(order = order.value))
    }
    val full = arrangement.shown.size >= max
    MaterialScreen(narrow = true, bar = { PageTopBar(title, onBack) }) { insets ->
        ScrollEdges(list)
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = insets) {
            item(key = HINT) { PageHint(hint) }
            itemsIndexed(order.value, key = { _, item -> item.id }) { index, item ->
                val label = stringResource(item.label)
                val moves = moveActions(index, order.value.indices) { onChange(arrangement.moved(index, it)) }
                val row = Modifier.reorderable(this, reorder, item.id)
                    .holdToReorder(reorder, item.id)
                    .semantics { customActions = moves }
                val handle = @Composable { DragHandle(reorder, item.id) }
                if (item == fixed) {
                    SettingRow(label, null, row, fixedLine, glyph = item.icon, trailing = { handle() })
                } else {
                    val on = item in arrangement.shown
                    val held = when {
                        !on -> fullLine.takeIf { full }
                        fixed == null && arrangement.shown.size == 1 -> fixedLine
                        else -> null
                    }
                    ToggleRow(label, on, null, row, note(item), held, item.icon, handle) {
                        onChange(arrangement.with(item, it))
                    }
                }
            }
        }
    }
}

private const val HINT = "hint"
