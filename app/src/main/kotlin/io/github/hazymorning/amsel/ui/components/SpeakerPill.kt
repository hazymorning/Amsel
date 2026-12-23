package io.github.hazymorning.amsel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.displayName
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.controls

@Composable
fun SpeakerPill(speaker: SpeakerUi, onClick: () -> Unit, named: Boolean = true, caret: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val style = pillWords()
    val description = stringResource(
        if (speaker.isPlaying) R.string.speaker_button_playing else R.string.speaker_button_description,
        speaker.displayName(),
    )
    Row(
        Modifier.pill(description, onClick, Sizes.SpeakerPill).padding(start = PillStart, end = PillEnd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlignedGlyph(SpeakerButtonGlyph, tint = colors.controls, size = wordGlyph(style))
        if (named) {
            Spacer(Modifier.width(GlyphGap))
            SpeakerName(
                speaker,
                style,
                colors.controls,
                Modifier.weight(1f, fill = false).clearAndSetSemantics {}.capToBaseline(style),
            )
        }
        if (caret) {
            Spacer(Modifier.width(CaretGap))
            AlignedGlyph(R.drawable.ic_dropdown, tint = colors.onSurfaceVariant, size = wordCaret(style))
        }
    }
}

@DrawableRes
internal val SpeakerButtonGlyph = R.drawable.ic_speaker

@Composable
fun SpeakerUi.label(): String = displayName().let { if (others > 0) "$it +$others" else it }

@Composable
internal fun SpeakerName(speaker: SpeakerUi, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val name = speaker.displayName()
    Row(modifier) {
        Words(
            name,
            style,
            color = color,
            modifier = Modifier.weight(1f, fill = false).alignByBaseline().trimStartBearing(name, style),
        )
        if (speaker.others > 0) {
            Text(
                "\u00A0+${speaker.others}",
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

val SpeakerPillLeast = 112.dp

private val PillStart = 20.dp
private val PillEnd = 18.dp
private val GlyphGap = 8.dp
private val CaretGap = 10.dp
