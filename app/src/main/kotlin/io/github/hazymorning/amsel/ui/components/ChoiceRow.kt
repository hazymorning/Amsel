package io.github.hazymorning.amsel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun <T> ChoiceSheet(
    title: String,
    values: List<T>,
    current: T?,
    label: @Composable (T) -> String,
    onPick: (T) -> Unit,
    name: String? = null,
    detail: String? = null,
    note: (@Composable (T) -> String?)? = null,
    glyph: ((T) -> Int)? = null,
) {
    val lead = if (glyph == null) RowLead.None else RowLead.Glyph
    val twoLines = note != null
    SheetColumn(
        title,
        end = sheetEnd(lead, twoLines),
        modifier = Modifier.selectableGroup(),
        name = name,
        gap = if (detail == null) Space.HeaderToRows else Space.HeaderToContent,
    ) {
        if (detail != null) {
            AlignedText(detail, Modifier.fillMaxWidth().padding(horizontal = Keyline.Margin))
            Spacer(Modifier.height(headerToRow(lead, twoLines)))
        }
        for (value in values) {
            ChoiceRow(
                label(value),
                selected = value == current,
                onClick = { onPick(value) },
                subtitle = note?.invoke(value),
                glyph = glyph?.invoke(value),
            )
        }
    }
}

@Composable
fun ChoiceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes glyph: Int? = null,
) {
    ListRow(
        title = title,
        modifier = modifier,
        subtitle = subtitle,
        lead = if (glyph == null) RowLead.None else RowLead.Glyph,
        selected = selected,
        role = Role.RadioButton,
        titleLines = 2,
        subtitleLines = 2,
        onClick = onClick,
        leading = glyph?.let { { AlignedGlyph(it, tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
    )
}

@Composable
fun ActionRow(@DrawableRes icon: Int, label: String, onClick: () -> Unit, lead: RowLead = RowLead.Glyph) {
    ListRow(
        title = label,
        lead = lead,
        titleLines = 2,
        onClick = onClick,
        leading = { AlignedGlyph(icon, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
}
