package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.AlignedGlyph
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.PrimaryButton
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetColumn
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.model.PlayOnUiState
import io.github.hazymorning.amsel.ui.model.displayName
import io.github.hazymorning.amsel.ui.model.glyph
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
internal fun GroupList(
    state: PlayOnUiState,
    onDone: (leaderId: String, add: List<String>, remove: List<String>) -> Unit,
) {
    val leader = state.leader ?: return
    val before = rememberSaveable(leader.id) { state.members.toList() }
    var chosen by rememberSaveable(leader.id) { mutableStateOf(before) }
    // The phone has its own string: German needs "mit diesem Handy", not the phone's name.
    val title = when {
        leader.isPhone -> stringResource(R.string.group_with_phone)
        else -> stringResource(R.string.group_with, leader.name)
    }
    SheetColumn(title, end = Space.SheetEdge) {
        state.choices.forEach { choice ->
            val ticked = choice.id in chosen
            ListRow(
                title = choice.displayName(),
                lead = RowLead.Glyph,
                role = Role.Checkbox,
                modifier = Modifier.semantics { toggleableState = ToggleableState(ticked) },
                textMaxWidth = SpeakerTextMax,
                onClick = { chosen = if (ticked) chosen - choice.id else chosen + choice.id },
                leading = {
                    val colors = MaterialTheme.colorScheme
                    AlignedGlyph(choice.glyph, tint = if (ticked) colors.onSurface else colors.onSurfaceVariant)
                },
                trailing = { RoundCheck(ticked) },
            )
        }
        Spacer(
            Modifier.height((Space.BeforeList - rowGlyphBottom(RowLead.Glyph, twoLines = false)).coerceAtLeast(0.dp)),
        )
        PrimaryButton(
            stringResource(R.string.done),
            onClick = { onDone(leader.id, chosen - before.toSet(), before - chosen.toSet()) },
            modifier = Modifier.padding(horizontal = Keyline.Margin).fillMaxWidth(),
        )
    }
}

@Composable
private fun RoundCheck(on: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(CheckSize)
            .clip(Shapes.Circle)
            .background(if (on) colors.onSurface else colors.surface.copy(alpha = 0f))
            .border(CheckRing, if (on) colors.onSurface else colors.outline, Shapes.Circle),
        contentAlignment = Alignment.Center,
    ) {
        if (on) AlignedGlyph(R.drawable.ic_check, tint = colors.surface, size = Sizes.IconSmall)
    }
}

private val CheckSize = 24.dp
private val CheckRing = 1.5.dp
