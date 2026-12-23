package io.github.hazymorning.amsel.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import io.github.hazymorning.amsel.R

fun accessibilityAction(label: String, action: () -> Unit) = CustomAccessibilityAction(label) {
    action()
    true
}

@Composable
fun moveActions(
    index: Int,
    places: IntRange,
    earlier: Int = R.string.move_up,
    later: Int = R.string.move_down,
    move: (to: Int) -> Unit,
): List<CustomAccessibilityAction> {
    val before = stringResource(earlier)
    val after = stringResource(later)
    return buildList {
        if (index > places.first) add(accessibilityAction(before) { move(index - 1) })
        if (index < places.last) add(accessibilityAction(after) { move(index + 1) })
    }
}
