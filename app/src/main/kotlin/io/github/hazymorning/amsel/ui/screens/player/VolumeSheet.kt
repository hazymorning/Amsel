package io.github.hazymorning.amsel.ui.screens.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.MemberVolume
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.GroupLabel
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.SheetQuestion
import io.github.hazymorning.amsel.ui.components.SheetSteps
import io.github.hazymorning.amsel.ui.components.label
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.theme.Space

/**
 * With a [limit], a bar stops there and the sheet then asks: louder, or stay. A bar let past asks no more while the
 * sheet is open.
 */
@Composable
fun VolumeSheetContent(
    speaker: String,
    level: Int?,
    members: List<MemberVolume>,
    limit: Int,
    onLevel: (Int) -> Unit,
    onMember: (id: String, level: Int) -> Unit,
) {
    val own = Volume(null, speaker, rememberLevel(level ?: 0), onLevel)
    val volumes = listOf(own) + members.map { member ->
        key(member.id) { Volume(member.id, member.name, rememberLevel(member.level)) { onMember(member.id, it) } }
    }
    var asking by remember { mutableStateOf<OverLimitRequest?>(null) }
    val allowed = remember { mutableStateSetOf<String?>() }
    BackHandler(enabled = asking != null) { asking = null }
    SheetSteps(asking, label = "volume") { ask ->
        if (ask != null) {
            val stay = stringResource(R.string.player_volume_percent, limit)
            val wanted = stringResource(R.string.player_volume_percent, ask.wanted)
            SheetQuestion(
                title = stringResource(R.string.player_volume),
                question = stringResource(R.string.player_volume_ask, ask.volume.name, stay),
                primary = stringResource(R.string.player_volume_ask_louder, wanted),
                onPrimary = {
                    allowed += ask.volume.memberId
                    ask.volume.level.change(ask.wanted)
                    ask.volume.onLevel(ask.wanted)
                    asking = null
                },
                secondary = stringResource(R.string.player_volume_ask_stay, stay),
                onSecondary = { asking = null },
            )
            return@SheetSteps
        }
        Column(Modifier.fillMaxWidth().padding(bottom = Space.SheetEdge)) {
            SheetHeader(stringResource(R.string.player_volume))
            Spacer(Modifier.height(Space.HeaderToContent))
            volumes.forEachIndexed { index, volume ->
                if (index == 1) {
                    val label = stringResource(R.string.player_volume_in_group)
                    GroupLabel(label, above = Space.S8, below = Space.LabelToContent)
                }
                if (index > 1) Spacer(Modifier.height(Space.S2))
                VolumeBar(
                    volume.name,
                    volume.level,
                    enabled = volume != own || level != null,
                    limit = if (volume.memberId in allowed) 0 else limit,
                    onLevel = volume.onLevel,
                    onPast = { asking = OverLimitRequest(volume, it) },
                )
            }
        }
    }
}

/** [memberId] is null for the speaker itself. */
private class Volume(val memberId: String?, val name: String, val level: LevelState, val onLevel: (Int) -> Unit)

private class OverLimitRequest(val volume: Volume, val wanted: Int)

@Composable
fun VolumeRoute() {
    val graph = LocalContext.current.graph
    val now by graph.playing.nowPlaying.collectAsStateWithLifecycle()
    val players by graph.data.speakers.players.collectAsStateWithLifecycle()
    val np = now ?: return
    val members = remember(players, np.speaker.id) { graph.speakerVolumes.members(players, np.speaker.id) }
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    VolumeSheetContent(
        speaker = np.speaker.label(),
        level = np.volume,
        members = members,
        limit = prefs?.volumeLimit ?: 0,
        onLevel = { graph.playback.control(PlayerControl.SetVolume(it)) },
        onMember = graph.speakerVolumes::set,
    )
}
