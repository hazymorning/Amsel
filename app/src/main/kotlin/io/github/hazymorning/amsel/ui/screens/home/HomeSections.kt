package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.Tip
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.components.TextAction
import io.github.hazymorning.amsel.ui.components.baselineFrame
import io.github.hazymorning.amsel.ui.components.moveActions
import io.github.hazymorning.amsel.ui.components.plus
import io.github.hazymorning.amsel.ui.components.rememberReorderState
import io.github.hazymorning.amsel.ui.components.reorderable
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.capHeight

@Composable
internal fun Sections(
    state: HomeUiState,
    actions: HomeActions,
    tip: Tip?,
    list: LazyListState,
    insets: PaddingValues,
    itemActions: List<CustomAccessibilityAction>,
) {
    val sections = remember(state.visible) { state.visible.associateBy { it.id } }
    val ids = remember(sections) { sections.keys.toList() }
    val order = remember(ids) { mutableStateOf(ids) }
    val reorder = rememberReorderState(list, order, { it }) { id, to -> actions.edit { move(id, to) } }
    val bars by rememberUpdatedState(insets)
    val home = remember(list) { DragScrollArea(list, vertical = true) { bars } }
    var sheet by rememberSaveable {
        mutableStateOf<Pair<EditSheet, String?>?>(
            if (state.editing && state.sections.isEmpty()) EditSheet.Option to null else null,
        )
    }
    var renaming by rememberSaveable(state.editing) { mutableStateOf<String?>(null) }
    val loading = stringResource(R.string.loading)
    val settings = actions.settings.takeUnless { state.editing || state.loading }
    LazyColumn(
        Modifier
            .fillMaxSize()
            .then(home.modifier)
            .then(if (state.loading) Modifier.clearAndSetSemantics { contentDescription = loading } else Modifier)
            .then(if (state.editing) Modifier else Modifier.holdToEdit { actions.setEditing(true) }),
        state = list,
        contentPadding = insets.plus(top = Space.Group),
        verticalArrangement = if (settings != null) TopWithLastAtBottom else Arrangement.Top,
        userScrollEnabled = !state.loading,
    ) {
        if (state.editing) {
            item(key = EDIT_HINT, contentType = EDIT_HINT) {
                AlignedText(
                    stringResource(R.string.home_edit_hint),
                    Modifier.fillMaxWidth().padding(start = Keyline.Margin, end = Keyline.Margin, bottom = Space.S8),
                )
            }
        } else if (tip != null && !state.loading) {
            tip(tip, actions.tipGone)
        }
        itemsIndexed(
            order.value.mapNotNull(sections::get),
            key = { _, section -> section.id },
            contentType = { _, section -> section.layout },
        ) { index, section ->
            val modifier = Modifier.reorderable(this, reorder, section.id)
            if (state.editing) {
                EditedSection(
                    section,
                    first = index == 0,
                    actions,
                    reorder,
                    moves = moveActions(index, ids.indices) { to -> actions.edit { move(section.id, to) } },
                    home,
                    renaming = renaming == section.id,
                    onRenaming = { on -> renaming = if (on) section.id else renaming.takeUnless { it == section.id } },
                    onSheet = { sheet = it to section.id },
                    modifier,
                )
            } else {
                Section(section, first = index == 0, actions, itemActions, modifier)
            }
        }
        if (!state.loading) {
            item(key = FOOTER, contentType = FOOTER) {
                if (state.editing) {
                    EditFooter(onAdd = {
                        sheet = EditSheet.Option to null
                    }, onReset = { sheet = EditSheet.Reset to null })
                } else {
                    Spacer(Modifier.height(Space.SectionToHeader))
                }
            }
        }
        if (settings != null) settingsFooter(list, settings)
    }
    val (kind, id) = sheet ?: return
    if (id != null && id !in sections) return
    EditSheets(
        kind,
        sections[id],
        state.spoken,
        state.rows,
        onEdit = actions.edit,
        onRename = { renaming = id },
        onClose = { sheet = null },
    )
}

// On any empty space, as on the launcher, so Home stays editable with every heading hidden.
@Composable
private fun Modifier.holdToEdit(onHold: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val hold by rememberUpdatedState(onHold)
    return pointerInput(Unit) {
        detectTapGestures(
            onLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                hold()
            },
        )
    }
}

@Composable
private fun EditFooter(onAdd: () -> Unit, onReset: () -> Unit) {
    val cap = with(LocalDensity.current) { capHeight(MaterialTheme.typography.bodyLarge) }
    Column(
        Modifier.fillMaxWidth().baselineFrame(top = Space.SectionToHeader + cap, bottom = Space.ListEnd),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TextAction(stringResource(R.string.home_edit_add_section), onAdd, icon = R.drawable.ic_add)
        Spacer(Modifier.height(Space.S8))
        TextAction(
            stringResource(R.string.home_reset),
            onReset,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private const val FOOTER = "footer"

private const val EDIT_HINT = "edit_hint"
