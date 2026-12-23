package io.github.hazymorning.amsel.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun SheetHeader(title: String, name: String? = null) {
    val style = MaterialTheme.typography.titleLarge
    Words(
        if (name == null) title else title + DOT_SEPARATOR + name,
        style = style,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = if (name == null) TITLE_LINES else TITLE_LINES + 1,
        shorter = listOfNotNull(name?.let { title + "\n" + it }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Keyline.Margin)
            .capToBaseline(style)
            .trimStartBearing(title, style)
            .semantics { heading() },
    )
}

private const val TITLE_LINES = 2

@Composable
fun SheetColumn(
    title: String,
    end: Dp,
    modifier: Modifier = Modifier,
    name: String? = null,
    gap: Dp = Space.HeaderToRows,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().sheetScroll(end = end)) {
        SheetHeader(title, name = name)
        Spacer(Modifier.height(gap))
        content()
    }
}

@Composable
fun Modifier.sheetScroll(state: ScrollState = rememberScrollState(), end: Dp, header: Boolean = true): Modifier {
    val rise = if (header) aboveCap(MaterialTheme.typography.titleLarge) else 0.dp
    return overhang(top = rise).sheetEdges(state, end).verticalScroll(state).padding(top = rise, bottom = end)
}

@Composable
fun <T> SheetSteps(step: T, label: String, content: @Composable (T) -> Unit) {
    val rise = aboveCap(MaterialTheme.typography.titleLarge)
    AnimatedContent(
        targetState = step,
        transitionSpec = { fadeIn(Motion.effects()) togetherWith fadeOut(Motion.effects()) using SizeTransform() },
        modifier = Modifier.fillMaxWidth().overhang(top = rise),
        label = label,
    ) { shown ->
        Box(Modifier.padding(top = rise)) { content(shown) }
    }
}

@Composable
fun sheetEnd(lead: RowLead, twoLines: Boolean): Dp =
    (Space.SheetEdge - rowGlyphBottom(lead, twoLines)).coerceAtLeast(0.dp)
