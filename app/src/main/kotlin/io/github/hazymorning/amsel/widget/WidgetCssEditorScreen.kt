package io.github.hazymorning.amsel.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.FieldNote
import io.github.hazymorning.amsel.ui.components.MaterialScreen
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.ScrollEdges
import io.github.hazymorning.amsel.ui.components.SecondaryButton
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.screens.settings.PageHint
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WidgetCssEditorRoute(navigator: Navigator) {
    val context = LocalContext.current
    val graph = context.graph
    val app = context.applicationContext
    val viewModel = viewModel {
        WidgetCssEditorViewModel(graph.widgets) { withContext(Dispatchers.IO) { wallpaperColor(app)?.let(::Color) } }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    WidgetCssEditorScreen(viewModel.text, state, viewModel::edit, viewModel::reset, navigator::back)
}

/** The widgets stay in sight while typing, unless the room above the keyboard is too small for them and the sheet. */
@Composable
internal fun WidgetCssEditorScreen(
    /** Null until read. */
    text: String?,
    state: WidgetCssEditorUiState,
    onEdit: (String) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val title = stringResource(R.string.widget_css)
    MaterialScreen(modifier, narrow = true, bar = { PageTopBar(title, onBack) }) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding()).imePadding()) {
            val pinned = maxHeight >= PinnedFrom
            if (!pinned) ScrollEdges(scroll)
            Column(Modifier.fillMaxSize()) {
                if (pinned) Stage(state)
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(scroll)
                        .padding(bottom = insets.calculateBottomPadding() + Space.ListEnd),
                ) {
                    if (!pinned) Stage(state)
                    PageHint(stringResource(R.string.widget_css_intro), Modifier.padding(top = Space.Group))
                    if (text != null) {
                        SheetField(text, state.problems, onEdit)
                        Problems(state.problems)
                    }
                    PageHint(stringResource(R.string.widget_css_parts), Modifier.padding(top = Space.Group))
                    if (text != null && text != WidgetCss.Amsel) {
                        SecondaryButton(
                            stringResource(R.string.widget_css_reset),
                            onReset,
                            Modifier.padding(horizontal = Keyline.Margin).fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Stage(state: WidgetCssEditorUiState) =
    WidgetStage(state.pictures, WidgetKind.NowPlaying.start, state.wallpaper, Modifier.padding(top = Space.S2))

@Composable
private fun SheetField(text: String, problems: List<CssProblem>, onEdit: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.widget_css_field)
    val marked = remember(problems, colors.errorContainer) {
        ProblemLines(problems.mapTo(HashSet()) { it.line }, colors.errorContainer)
    }
    BasicTextField(
        value = text,
        onValueChange = onEdit,
        modifier = Modifier
            .padding(horizontal = Keyline.Margin)
            .fillMaxWidth()
            .semantics { contentDescription = label },
        textStyle = MaterialTheme.typography.bodyMedium.copy(colors.onSurface, fontFamily = FontFamily.Monospace),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        visualTransformation = marked,
        decorationBox = { field ->
            Box(
                Modifier
                    .heightIn(min = Sizes.FieldHeight)
                    .clip(Shapes.Tile)
                    .background(colors.surfaceContainerLow)
                    .padding(Space.S4),
            ) { field() }
        },
    )
}

@Composable
private fun Problems(problems: List<CssProblem>) {
    if (problems.isEmpty()) return
    val notes = Modifier.padding(horizontal = Keyline.Margin)
    for (problem in problems.take(SHOWN_PROBLEMS)) FieldNote(problem.said(), notes, error = true)
    val more = problems.size - SHOWN_PROBLEMS
    if (more > 0) FieldNote(pluralStringResource(R.plurals.widget_css_more, more, more), notes, error = true)
}

@Composable
private fun CssProblem.said(): String {
    val quoted = quoted(what)
    return when (kind) {
        CssProblem.Kind.Part -> stringResource(R.string.widget_css_part, line, quoted)
        CssProblem.Kind.Property -> stringResource(R.string.widget_css_property, line, quoted)
        CssProblem.Kind.Value -> stringResource(R.string.widget_css_value, line, quoted)
        CssProblem.Kind.Unset -> stringResource(R.string.widget_css_unset, line, quoted)
        CssProblem.Kind.AtRule -> stringResource(R.string.widget_css_at_rule, line)
        CssProblem.Kind.Shape -> stringResource(R.string.widget_css_shape, line)
        CssProblem.Kind.Brace -> stringResource(R.string.widget_css_brace, line)
    }
}

/** On one line, and short enough to quote in a sentence. */
private fun quoted(what: String): String {
    val line = what.split(' ', '\t', '\n', '\r', '\u000c').filter { it.isNotEmpty() }.joinToString(" ")
    return if (line.length <= QUOTED) line else line.take(QUOTED - 1) + "…"
}

/** The lines a problem is told for, marked in the sheet. */
private data class ProblemLines(val lines: Set<Int>, val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (lines.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val marked = AnnotatedString.Builder(text)
        val written = text.text
        var line = 1
        var start = 0
        for (at in 0..written.length) {
            if (at < written.length && written[at] != '\n') continue
            if (line in lines && at > start) marked.addStyle(SpanStyle(background = color), start, at)
            line++
            start = at + 1
        }
        return TransformedText(marked.toAnnotatedString(), OffsetMapping.Identity)
    }
}

private const val SHOWN_PROBLEMS = 5
private const val QUOTED = 40

/** The widgets and about ten lines of the sheet. */
private val PinnedFrom = 460.dp
