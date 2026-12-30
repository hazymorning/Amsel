package io.github.hazymorning.amsel.ui.screens.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.PlayOnAction
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.AlignedGlyph
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.PlayBars
import io.github.hazymorning.amsel.ui.components.PrimaryButton
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SecondaryButton
import io.github.hazymorning.amsel.ui.components.SheetColumn
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.SheetQuestion
import io.github.hazymorning.amsel.ui.components.SheetSteps
import io.github.hazymorning.amsel.ui.components.click
import io.github.hazymorning.amsel.ui.components.label
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.PlayOnUiState
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.glyph
import io.github.hazymorning.amsel.ui.screens.settings.FromAwayRow
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space
import kotlinx.coroutines.launch

/** Opens at the group's step when [startGrouping]. A [question] covers either step. */
@Composable
fun PlayOnSheetContent(
    state: PlayOnUiState,
    question: PlayOnQuestion?,
    startGrouping: Boolean,
    onSelect: (SpeakerUi) -> Unit,
    onGroup: (leaderId: String, add: List<String>, remove: List<String>) -> Unit,
    onUngroup: () -> Unit,
    onMove: (SpeakerUi) -> Unit,
    onSwitch: (SpeakerUi) -> Unit,
    onFromAway: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    var grouping by rememberSaveable { mutableStateOf(startGrouping) }
    BackHandler(enabled = question != null, onBack = onBack)
    BackHandler(enabled = grouping && question == null) { grouping = false }
    val step = when {
        question != null -> PlayOnStep.Question
        grouping && state.choices.isNotEmpty() -> PlayOnStep.Group
        grouping && !state.known -> PlayOnStep.Waiting
        else -> PlayOnStep.List
    }
    SheetSteps(step, label = "play-on") { shown ->
        when (shown) {
            PlayOnStep.List -> SpeakerList(state, onSelect, onGrouping = { grouping = true }, onUngroup, onFromAway)

            PlayOnStep.Group -> GroupList(state) { leaderId, add, remove ->
                grouping = false
                onGroup(leaderId, add, remove)
            }

            PlayOnStep.Question -> question?.let { MoveQuestion(it, onMove, onSwitch) }

            PlayOnStep.Waiting -> Column(Modifier.fillMaxWidth().padding(bottom = Space.SheetEdge)) {
                SheetHeader(stringResource(R.string.group))
            }
        }
    }
}

private enum class PlayOnStep { List, Group, Question, Waiting }

// Asked where a switch would stop music: on the busy speaker tapped, or on the one being left.
@Composable
private fun MoveQuestion(question: PlayOnQuestion, onMove: (SpeakerUi) -> Unit, onSwitch: (SpeakerUi) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val target = question.target
    val there = target.label()
    val busy = target.isPlaying
    val sentence = when {
        busy && target.song != null -> stringResource(R.string.player_ask_busy, there, target.song, question.title)
        busy -> stringResource(R.string.player_ask_busy_unknown, there, question.title)
        else -> stringResource(R.string.player_ask_leaving, question.title, question.from.label())
    }
    SheetQuestion(
        title = stringResource(R.string.player_play_on),
        question = sentence,
        primary = stringResource(if (busy) R.string.player_play_there else R.string.player_take_along),
        onPrimary = {
            haptics.click()
            onMove(target)
        },
        secondary = stringResource(if (busy) R.string.player_show_playing else R.string.player_leave_there),
        onSecondary = {
            haptics.click()
            onSwitch(target)
        },
    )
}

@Composable
private fun SpeakerList(
    state: PlayOnUiState,
    onSelect: (SpeakerUi) -> Unit,
    onGrouping: () -> Unit,
    onUngroup: () -> Unit,
    onFromAway: (Boolean) -> Unit,
) {
    val canGroup = state.choices.isNotEmpty()
    val buttons = canGroup || state.grouped
    val rowsEnd = sheetEnd(RowLead.Glyph, twoLines = true)
    val haptics = LocalHapticFeedback.current
    SheetColumn(
        stringResource(R.string.player_play_on),
        end = if (buttons) Space.SheetEdge else rowsEnd,
        modifier = Modifier.selectableGroup(),
    ) {
        // An unavailable speaker cannot be chosen; only the one in use stays, to show it is unavailable.
        state.speakers.filter { it.available || it.id == state.currentId }.forEach { speaker ->
            SpeakerRow(speaker, selected = speaker.id == state.currentId, onClick = { onSelect(speaker) })
        }
        if (state.away) FromAwayRow(on = false, shape = null, onChange = onFromAway)
        if (!buttons) return@SheetColumn
        Spacer(Modifier.height((Space.BeforeList - rowGlyphBottom(RowLead.Glyph, twoLines = true)).coerceAtLeast(0.dp)))
        val wide = Modifier.padding(horizontal = Keyline.Margin).fillMaxWidth()
        if (canGroup) {
            PrimaryButton(
                stringResource(if (state.members.isEmpty()) R.string.group else R.string.group_change),
                onClick = {
                    haptics.click()
                    onGrouping()
                },
                modifier = wide,
            )
        }
        if (state.grouped) {
            if (canGroup) Spacer(Modifier.height(Space.S2))
            SecondaryButton(
                stringResource(R.string.ungroup_all),
                onClick = {
                    haptics.click()
                    onUngroup()
                },
                modifier = wide,
            )
        }
    }
}

@Composable
fun TransferSheetContent(speakers: List<SpeakerUi>, onTransfer: (SpeakerUi) -> Unit) {
    SheetColumn(stringResource(R.string.player_transfer), sheetEnd(RowLead.Glyph, twoLines = true)) {
        speakers.forEach { speaker ->
            SpeakerRow(speaker, selected = false, role = Role.Button, onClick = { onTransfer(speaker) })
        }
    }
}

@Composable
internal fun speakerLine(speaker: SpeakerUi): String {
    val holds = speaker.song?.let { listOfNotNull(it, speaker.artist).joinToString(DOT_SEPARATOR) }
    // A paused speaker says so: the song alone would read as playing.
    return when {
        !speaker.available -> stringResource(R.string.player_not_available)
        speaker.isPlaying -> holds ?: stringResource(R.string.player_playing)
        holds != null -> stringResource(R.string.player_paused, holds)
        else -> stringResource(R.string.player_not_playing)
    }
}

@Composable
private fun SpeakerRow(speaker: SpeakerUi, selected: Boolean, onClick: () -> Unit, role: Role = Role.RadioButton) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val plays = speaker.available && speaker.isPlaying
    val subtitle = speakerLine(speaker)
    ListRow(
        // A group shows as one speaker, named as the speaker button names it: "Office +2".
        title = speaker.label(),
        subtitle = subtitle,
        lead = RowLead.Glyph,
        playing = plays,
        mark = if (plays) ({ PlayBars(moving = true) }) else null,
        selected = selected,
        enabled = speaker.available,
        textMaxWidth = SpeakerTextMax,
        role = role,
        onClick = {
            haptics.click()
            onClick()
        },
        leading = {
            AlignedGlyph(speaker.glyph, tint = if (selected) colors.onSurface else colors.onSurfaceVariant)
        },
    )
}

internal val SpeakerTextMax = 240.dp

@Immutable
data class PlayOnQuestion(val target: SpeakerUi, val title: String, val from: SpeakerUi)

@Composable
fun PlayOnRoute(onDone: () -> Unit, grouping: Boolean = false) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val current by graph.playing.speaker.collectAsStateWithLifecycle()
    val state by remember(current.id) { graph.groups.playOn(current.id) }
        .collectAsStateWithLifecycle(remember(current.id) { graph.groups.playOnNow(current.id) })
    var question by remember { mutableStateOf<PlayOnQuestion?>(null) }
    // Just back home, the speakers appear as soon as that is known.
    LaunchedEffect(Unit) { graph.data.speakerAccess.allowsSpeakers() }
    PlayOnSheetContent(
        state,
        question,
        startGrouping = grouping,
        onSelect = { target ->
            scope.launch {
                if (graph.playOn.choose(target) == PlayOnAction.Ask) {
                    question = PlayOnQuestion(target, graph.playing.nowPlaying.value?.title.orEmpty(), current)
                } else {
                    onDone()
                }
            }
        },
        onGroup = graph.groups::set,
        onUngroup = graph.groups::ungroupAll,
        onMove = { target ->
            graph.playOn.moveTo(target)
            onDone()
        },
        onSwitch = { target ->
            scope.launch {
                graph.playOn.select(target)
                onDone()
            }
        },
        onFromAway = { graph.saveSetting { setSpeakersFromAway(it) } },
        onBack = { question = null },
    )
}

@Composable
fun TransferRoute(onDone: () -> Unit) {
    val graph = LocalContext.current.graph
    val speakers by graph.playOn.transferTargets.collectAsStateWithLifecycle()
    TransferSheetContent(
        speakers,
        onTransfer = { target ->
            graph.playOn.moveTo(target)
            onDone()
        },
    )
}
