package io.github.hazymorning.amsel.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.playback.skipBackText
import io.github.hazymorning.amsel.playback.skipForwardText
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.byline
import io.github.hazymorning.amsel.ui.model.sideSwipe
import io.github.hazymorning.amsel.ui.navigation.DockControl
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.dockLine

private val Inset = Keyline.Margin

private val ControlsInset = Space.S10

private val BeforePlay = Space.S6

@Composable
internal fun PlayerCard(
    nowPlaying: NowPlayingUi?,
    speaker: SpeakerUi,
    controls: List<DockControl>,
    actions: DockActions,
    covered: Boolean,
    edges: PaddingValues,
    modifier: Modifier,
) {
    val last = remember { mutableStateOf(nowPlaying) }
    SideEffect { if (nowPlaying != null) last.value = nowPlaying }
    val colors = MaterialTheme.colorScheme
    val raised = remember(colors) { colors.copy(surfaceContainerLow = colors.surfaceContainerHigh) }
    MaterialTheme(colorScheme = raised) {
        Box(modifier.fillMaxWidth()) {
            Crossfade(nowPlaying != null, animationSpec = Motion.effects(), label = "player") { playing ->
                val shown = nowPlaying ?: last.value
                if (playing && shown != null) {
                    PlayerRow(shown, speaker, controls, actions, covered, edges)
                } else {
                    IdleRow(speaker, actions.playOn, speakerButton = DockControl.Speaker in controls, edges)
                }
            }
        }
    }
}

@Composable
private fun IdleRow(speaker: SpeakerUi, onSpeaker: () -> Unit, speakerButton: Boolean, edges: PaddingValues) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val words = stringResource(R.string.player_not_playing)
    val end = if (speakerButton) (ControlsInset - endReach(DockControl.Speaker.icon)).coerceAtLeast(0.dp) else Inset
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = stringResource(R.string.speaker),
                role = Role.Button,
                onClick = onSpeaker,
            )
            .padding(edges)
            .padding(start = Inset, end = end)
            .heightIn(min = Sizes.DockArt),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(null, Modifier.size(Sizes.DockArt), MediaKind.Track)
        Spacer(Modifier.width(Space.Sibling))
        RowLines(type.titleMedium, besideCover = true, Modifier.weight(1f), type.dockLine, Space.S1) {
            SpeakerName(speaker, type.titleMedium, colors.onSurface)
            Words(
                words,
                type.dockLine,
                color = colors.onSurfaceVariant,
                modifier = Modifier.trimStartBearing(words, type.dockLine),
            )
        }
        if (speakerButton) {
            Spacer(Modifier.width(BeforePlay))
            IconAction(
                DockControl.Speaker.icon,
                stringResource(DockControl.Speaker.label),
                onSpeaker,
                tint = colors.onSurface,
            )
        }
    }
}

@Composable
private fun PlayerRow(
    state: NowPlayingUi,
    speaker: SpeakerUi,
    controls: List<DockControl>,
    actions: DockActions,
    covered: Boolean,
    edges: PaddingValues,
) {
    val openLabel = stringResource(R.string.open_now_playing)
    val resources = LocalResources.current
    val nextLabel = if (state.spoken) resources.skipForwardText() else stringResource(state.nextLabel)
    val previousLabel = if (state.spoken) resources.skipBackText() else stringResource(state.previousLabel)
    val skip: (Boolean) -> Unit = { forward -> actions.control(sideSwipe(forward, state.spoken)) }
    val swipe = rememberSideSwipeState(
        state.key ?: state.title,
        enabled = if (state.spoken) state.canSeek else state.canSkip,
        onGo = skip,
    )
    val endSpare = when (val end = controls.lastOrNull() ?: DockControl.PlayPause) {
        DockControl.PlayPause -> (Sizes.TouchTarget - PlayDisc) / 2
        DockControl.Next -> if (state.spoken) endReach(R.drawable.ic_skip_forward, PlayGlyph) else endReach(end.icon)
        DockControl.Previous -> if (state.spoken) endReach(R.drawable.ic_skip_back, PlayGlyph) else endReach(end.icon)
        else -> endReach(end.icon)
    }
    val arrangeLabel = stringResource(R.string.dock_arrange)
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                null,
                indication = null,
                role = Role.Button,
                onClick = actions.open,
                onLongClickLabel = arrangeLabel,
                onLongClick = actions.arrange,
            )
            .then(swipe.detect)
            .semantics {
                onClick(label = openLabel) {
                    actions.open()
                    true
                }
                customActions = listOf(
                    accessibilityAction(nextLabel) { skip(true) },
                    accessibilityAction(previousLabel) { skip(false) },
                )
            }
            .padding(edges)
            .padding(start = Inset, end = (ControlsInset - endSpare).coerceAtLeast(0.dp))
            .heightIn(min = Sizes.DockArt),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            state.art,
            Modifier.size(Sizes.DockArt),
            if (state.spoken) state.kind else MediaKind.Track,
            name = state.album ?: state.title,
        )
        Spacer(Modifier.width(Space.Sibling))
        PlayerWords(state, speaker, Modifier.weight(1f), song = swipe.follow, runs = !covered)
        Spacer(Modifier.width(BeforePlay))
        controls.forEach { control -> DockButton(control, state, actions) }
    }
}

@Composable
private fun PlayerWords(state: NowPlayingUi, speaker: SpeakerUi, modifier: Modifier, song: Modifier, runs: Boolean) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val artist = state.byline()
    val line = remember(state.title, artist) {
        listOf(state.title, artist).filter { it.isNotBlank() }.joinToString(DOT_SEPARATOR)
    }
    RowLines(type.titleMedium, besideCover = true, modifier, type.dockLine, Space.S1) {
        SpeakerName(speaker, type.titleMedium, colors.onSurface)
        MarqueeText(
            line,
            type.dockLine,
            colors.onSurfaceVariant,
            song.trimStartBearing(line, type.dockLine),
            runs = runs,
        )
    }
}
