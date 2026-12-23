package io.github.hazymorning.amsel.app

import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.api.Player
import io.github.hazymorning.amsel.api.withMembers
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.playback.failureText
import kotlinx.coroutines.CoroutineScope

@Immutable
data class MemberVolume(val id: String, val name: String, val level: Int)

class GroupVolumeController(
    private val data: DataGraph,
    private val messages: MessageController,
    scope: CoroutineScope,
) {
    private val volumes = VolumeSender(scope, data.session.api::setOwnVolume) { id, level, error ->
        val name = data.speakers.players.value[id]?.shownName.orEmpty()
        messages.show(failureText(error), name, retry = { set(id, level) })
    }

    fun members(players: Map<String, Player>, leaderId: String): List<MemberVolume> {
        val members = players.withMembers(leaderId)
        if (members.size < 2) return emptyList()
        return members.mapNotNull { member ->
            member.volumeLevel?.takeIf { member.volumeControl != NO_CONTROL }
                ?.let { MemberVolume(member.playerId, member.shownName, it) }
        }
    }

    fun set(playerId: String, level: Int) {
        volumes.set(playerId, level.coerceIn(0, 100))
    }
}

private const val NO_CONTROL = "none"
