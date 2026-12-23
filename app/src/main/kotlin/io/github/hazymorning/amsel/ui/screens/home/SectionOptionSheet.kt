package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.components.ChoiceRow
import io.github.hazymorning.amsel.ui.components.GroupLabel
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SearchField
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.headerToRow
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.components.sheetScroll
import io.github.hazymorning.amsel.ui.model.SpokenWord
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space
import java.text.Normalizer
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

internal data class OptionChoice(
    val name: String,
    val option: SectionOption,
    val chosen: Boolean,
    val row: RecommendationRow? = null,
)

internal data class OptionChoices(val label: String, val choices: List<OptionChoice>)

internal fun List<OptionChoices>.matching(query: String): List<OptionChoices> {
    val words = query.folded().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return mapNotNull { group ->
        val label = group.label.folded()
        val kept = group.choices.filter { choice ->
            val name = choice.name.folded()
            words.all { it in label || it in name }
        }
        if (kept.isEmpty()) null else group.copy(choices = kept)
    }
}

private fun String.folded(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(MARKS, "")

private val MARKS = Regex("\\p{Mn}+")

@Composable
private fun optionChoices(
    current: SectionOption?,
    spoken: SpokenWord,
    rows: List<RecommendationRow>,
    currentRow: RecommendationRow?,
): List<OptionChoices> {
    val resources = LocalResources.current
    val services = stringResource(R.string.home_option_recommendations)
    return remember(current, spoken, rows, currentRow, resources, services) {
        val own = OptionGroup.entries.mapNotNull { group ->
            val shown = group.options.filter { it == current || it.isOffered(spoken) }
            if (shown.isEmpty()) return@mapNotNull null
            OptionChoices(
                resources.getString(group.label(shown)),
                shown.map { OptionChoice(resources.getString(it.choice), it, chosen = it == current) },
            )
        }
        val gone = currentRow?.takeIf { row -> rows.none { it.key == row.key } }
        val offered = (listOfNotNull(gone) + rows).groupBy { it.provider }.values.map { group ->
            OptionChoices(
                group.firstNotNullOfOrNull { row -> row.serviceName.takeIf { it.isNotBlank() } } ?: services,
                group.map { row ->
                    OptionChoice(
                        row.name,
                        SectionOption.Recommendations,
                        chosen = row.key == currentRow?.key,
                        row = row,
                    )
                },
            )
        }
        own + offered
    }
}

@Composable
internal fun SectionOptionSheetContent(
    current: SectionOption?,
    spoken: SpokenWord,
    rows: List<RecommendationRow>,
    currentRow: RecommendationRow?,
    title: String,
    onRow: (RecommendationRow) -> Unit,
    onSelect: (SectionOption) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val all = optionChoices(current, spoken, rows, currentRow)
    val groups = remember(all, query) { all.matching(query) }
    val scroll = rememberScrollState()
    val chosenMiddle = remember { mutableIntStateOf(UNPLACED) }
    val listHeight = remember { mutableIntStateOf(UNPLACED) }
    var openHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val (middle, height) = snapshotFlow { chosenMiddle.intValue to listHeight.intValue }
            .first { (middle, height) -> middle != UNPLACED && height != UNPLACED }
        scroll.scrollTo(middle - height / 2)
    }
    LaunchedEffect(query) { if (query.isNotEmpty()) scroll.scrollTo(0) }
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val placed = Modifier.onPlaced {
        chosenMiddle.intValue = (it.positionInParent().y + it.size.height / 2f).roundToInt()
    }
    val betweenGroups = Space.S16 - rowGlyphBottom(RowLead.None, twoLines = false)
    val toRows = headerToRow(RowLead.None, twoLines = false)
    Column(Modifier.fillMaxWidth()) {
        SheetHeader(title)
        Spacer(Modifier.height(Space.HeaderToContent))
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.home_what_search),
            clearLabel = stringResource(R.string.search_clear),
            onClear = { query = "" },
            onSearch = { focus.clearFocus() },
            fill = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        Column(
            Modifier
                .weight(1f, fill = false)
                .then(if (query.isEmpty()) Modifier else Modifier.heightIn(min = with(density) { openHeight.toDp() }))
                .onSizeChanged {
                    listHeight.intValue = it.height
                    if (query.isEmpty()) openHeight = it.height
                }
                .sheetScroll(scroll, end = sheetEnd(RowLead.None, twoLines = false), header = false)
                .selectableGroup(),
        ) {
            if (groups.isEmpty()) {
                AlignedText(
                    stringResource(R.string.search_nothing_found, query.trim()),
                    Modifier.fillMaxWidth().padding(start = Keyline.Margin, end = Keyline.Margin, top = Space.S8),
                )
            }
            groups.forEachIndexed { index, group ->
                GroupLabel(group.label, above = if (index == 0) Space.S8 else betweenGroups, below = toRows)
                group.choices.forEach { choice ->
                    ChoiceRow(
                        choice.name,
                        choice.chosen,
                        { if (choice.row != null) onRow(choice.row) else onSelect(choice.option) },
                        if (choice.chosen) placed else Modifier,
                    )
                }
            }
        }
    }
}

private const val UNPLACED = -1
