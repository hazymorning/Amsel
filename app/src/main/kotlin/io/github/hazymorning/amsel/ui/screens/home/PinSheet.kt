package io.github.hazymorning.amsel.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.home.HomeItem
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.SectionItems
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.ActionRow
import io.github.hazymorning.amsel.ui.components.Artwork
import io.github.hazymorning.amsel.ui.components.LabelledField
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.PrimaryButton
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.SheetSteps
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.components.sheetScroll
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space

/**
 * A section of pins as Pin to Home offers it: a null [title] is the option's own name; [names] are its first loaded
 * pins', and [empty] says it holds none.
 */
@Immutable
data class PinSectionUi(
    val id: String,
    val title: String?,
    val names: List<String>,
    val art: ArtRef?,
    val empty: Boolean = names.isEmpty(),
)

internal fun pinSections(
    layout: HomeLayout?,
    items: Map<SectionOption, SectionItems>?,
    media: (HomeItem) -> MediaUi,
): List<PinSectionUi> {
    val loaded = items?.get(SectionOption.Pinned)?.items.orEmpty().associateBy { it.uri }
    return layout?.sections.orEmpty().filter { it.option == SectionOption.Pinned }.map { section ->
        val first = section.pins.mapNotNull(loaded::get).take(FIRST_PINS).map(media)
        val covers = first.mapNotNull { it.art }
        val art = covers.firstOrNull()?.copy(quarters = covers.takeIf { it.size == FIRST_PINS }.orEmpty())
        PinSectionUi(section.id, section.title, first.map { it.title }, art, empty = section.pins.isEmpty())
    }
}

private const val FIRST_PINS = 4

/** Pin to Home: one of Home's sections of pins, or a new one named in a second step. */
@Composable
fun PinSheetContent(
    sections: List<PinSectionUi>,
    onPick: (id: String) -> Unit,
    onCreate: (name: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = naming) { naming = false }
    SheetSteps(naming, label = "pin", modifier = modifier) { shown ->
        if (shown) NewSection(onCreate) else PinChoices(sections, onPick, onNew = { naming = true })
    }
}

@Composable
private fun PinChoices(sections: List<PinSectionUi>, onPick: (String) -> Unit, onNew: () -> Unit) {
    val pinned = stringResource(R.string.home_option_pinned)
    val nothing = stringResource(R.string.home_pin_none)
    Column(
        Modifier
            .fillMaxWidth()
            .sheetScroll()
            .padding(bottom = sheetEnd(RowLead.GlyphUnderCover, twoLines = false)),
    ) {
        SheetHeader(stringResource(R.string.home_action_pin))
        Spacer(Modifier.height(Space.HeaderToRows))
        sections.forEach { section ->
            ListRow(
                title = section.title ?: pinned,
                subtitle = if (section.empty) nothing else section.names.joinToString(", ").ifEmpty { null },
                lead = RowLead.Cover,
                onClick = { onPick(section.id) },
                leading = { Artwork(section.art, Modifier.size(Sizes.RowArt), glyph = R.drawable.ic_pin) },
            )
        }
        ActionRow(R.drawable.ic_add, stringResource(R.string.home_pin_new), onNew, lead = RowLead.GlyphUnderCover)
    }
}

@Composable
private fun NewSection(onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val ready = name.isNotBlank()
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocus() }
    Column(Modifier.fillMaxWidth().sheetScroll().padding(bottom = Space.SheetEdge)) {
        SheetHeader(stringResource(R.string.home_pin_new))
        Spacer(Modifier.height(Space.HeaderToContent))
        Column(Modifier.padding(horizontal = Keyline.Margin)) {
            LabelledField(
                name,
                { name = it.take(HomeLayout.MAX_TITLE) },
                stringResource(R.string.home_edit_rename),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (ready) onCreate(name) }),
                fieldModifier = Modifier.focusRequester(field),
                fill = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            Spacer(Modifier.height(Space.Group))
            PrimaryButton(
                stringResource(R.string.home_pin_create),
                onClick = { onCreate(name) },
                modifier = Modifier.fillMaxWidth(),
                enabled = ready,
            )
        }
    }
}

/** [onClose] hides the sheet, then runs what was chosen, once however often it is tapped. */
@Composable
fun PinRoute(item: MediaUi, onClose: (then: () -> Unit) -> Unit) {
    val graph = LocalContext.current.graph
    val layout by graph.data.home.layout.collectAsStateWithLifecycle()
    val items by graph.data.home.items.collectAsStateWithLifecycle()
    val sections = remember(layout, items) { pinSections(layout, items, graph.mapper::media) }
    PinSheetContent(
        sections,
        onPick = { section -> onClose { graph.actions.pin(item.key, section) } },
        onCreate = { name -> onClose { graph.actions.pinToNew(item.key, name) } },
    )
}
