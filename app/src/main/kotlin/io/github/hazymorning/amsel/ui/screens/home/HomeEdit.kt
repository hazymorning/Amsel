package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.ui.components.DropdownChip
import io.github.hazymorning.amsel.ui.components.MoreButton
import io.github.hazymorning.amsel.ui.components.Words
import io.github.hazymorning.amsel.ui.components.capToBaseline
import io.github.hazymorning.amsel.ui.components.overhang
import io.github.hazymorning.amsel.ui.components.textGlyphWidth
import io.github.hazymorning.amsel.ui.components.trimSideBearings
import io.github.hazymorning.amsel.ui.components.trimStartBearing
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.capHeight
import kotlin.math.roundToInt

@Composable
internal fun SectionTitleLine(
    title: String,
    titled: Boolean,
    renaming: Boolean,
    onRenaming: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    moves: List<CustomAccessibilityAction>,
    onMore: () -> Unit,
) {
    val cap = with(LocalDensity.current) { capHeight(MaterialTheme.typography.titleLarge) }
    Row(Modifier.fillMaxWidth().padding(horizontal = Keyline.Margin)) {
        SectionTitleField(title, titled, renaming, onRenaming, onRename, moves, Modifier.weight(1f))
        Spacer(Modifier.width(Space.Sibling))
        Box(Modifier.height(cap), contentAlignment = Alignment.Center) {
            MoreButton(title, onMore, Modifier.overhang(top = Sizes.TouchTarget / 2, bottom = Sizes.TouchTarget / 2))
        }
    }
}

@Composable
private fun SectionTitleField(
    title: String,
    titled: Boolean,
    renaming: Boolean,
    onRenaming: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    moves: List<CustomAccessibilityAction>,
    modifier: Modifier,
) {
    val ink = MaterialTheme.colorScheme.run { if (titled) onSurface else outline }
    val style = MaterialTheme.typography.titleLarge.copy(color = ink)
    if (!renaming) {
        val reach = with(LocalDensity.current) { ((Sizes.TouchTarget - capHeight(style)) / 2).coerceAtLeast(0.dp) }
        Words(
            title,
            style,
            color = ink,
            maxLines = TITLE_LINES,
            modifier = modifier
                .overhang(top = reach, bottom = reach)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClickLabel = stringResource(R.string.home_edit_rename_action),
                    role = Role.Button,
                ) { onRenaming(true) }
                .semantics {
                    heading()
                    customActions = moves
                }
                .padding(vertical = reach)
                .capToBaseline(style)
                .trimStartBearing(title, style),
        )
        return
    }
    var text by remember { mutableStateOf(TextFieldValue(title, TextRange(title.length))) }
    var focused by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    fun end() {
        if (!ended && text.text.trim() != title) onRename(text.text)
        ended = true
    }
    DisposableEffect(Unit) { onDispose { end() } }
    LaunchedEffect(Unit) { field.requestFocus() }
    val label = stringResource(R.string.home_edit_rename)
    BasicTextField(
        text,
        onValueChange = {
            val words = it.text.filterNot { c -> c == '\n' || c == '\r' }
            text = it.copy(text = words)
            if (words.length < it.text.length) focus.clearFocus()
        },
        textStyle = style,
        maxLines = TITLE_LINES,
        cursorBrush = SolidColor(ink),
        keyboardOptions = SectionNameKeyboard,
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier = modifier
            .focusRequester(field)
            .semantics { contentDescription = label }
            .onFocusChanged {
                if (focused && !it.isFocused) {
                    end()
                    onRenaming(false)
                }
                focused = it.isFocused
            }
            .fieldCapToBaseline(style)
            .trimStartBearing(text.text, style),
    )
}

internal val SectionNameKeyboard =
    KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)

private const val TITLE_LINES = 2

@Composable
private fun Modifier.fieldCapToBaseline(style: TextStyle): Modifier {
    val measurer = rememberTextMeasurer()
    return layout { measurable, constraints ->
        val line = measurer.measure("", style)
        val baseline = line.firstBaseline.roundToInt()
        val over = baseline - capHeight(style).roundToPx()
        val under = line.size.height - baseline
        val field = measurable.measure(constraints)
        layout(field.width, (field.height - over - under).coerceAtLeast(0)) { field.place(0, -over) }
    }
}

@Composable
internal fun SectionSentence(section: SectionUi, onOption: () -> Unit, onLayout: () -> Unit) {
    val sentence = Sentence.of(stringResource(R.string.home_edit_sentence))
    val what = section.row?.name ?: stringResource(section.option.inSentence)
    val how = stringResource(section.layout.inSentence)
    val whatName = section.row?.name ?: stringResource(section.option.choice)
    val howName = stringResource(section.layout.label)
    val style = MaterialTheme.typography.bodyLarge
    val lead = max(textGlyphWidth(sentence.before, style), textGlyphWidth(sentence.between, style))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Keyline.Margin),
        verticalArrangement = Arrangement.spacedBy(Space.S3),
    ) {
        SentenceLine(sentence.before, lead) {
            DropdownChip(what, onOption, it, contentDescription = stringResource(R.string.home_edit_what_is, whatName))
        }
        if (section.option != SectionOption.Search) {
            SentenceLine(sentence.between, lead) {
                DropdownChip(how, onLayout, it, contentDescription = stringResource(R.string.home_edit_how_is, howName))
            }
        }
    }
}

@Composable
private fun SentenceLine(word: String, lead: Dp, chip: @Composable (Modifier) -> Unit) {
    val style = MaterialTheme.typography.bodyLarge
    Row(horizontalArrangement = Arrangement.spacedBy(Space.Part)) {
        Box(Modifier.width(lead).alignByBaseline()) {
            Text(
                word,
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.capToBaseline(style).trimSideBearings(word, style),
            )
        }
        chip(Modifier.weight(1f, fill = false).alignByBaseline())
    }
}
