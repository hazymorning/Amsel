package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.isGrouped
import io.github.hazymorning.amsel.api.leaveGroup

/** Whether a speaker plays together with others, and how it stops doing so. */
class GroupMembership(private val api: MaApi, private val speakers: SpeakerRepository) {
    suspend fun has(playerId: String): Boolean = listed().isGrouped(playerId)

    /** The others hear nothing more of what [playerId] is asked for. */
    suspend fun leave(playerId: String) = api.leaveGroup(playerId, listed())

    private suspend fun listed() = speakers.run {
        ensureListed()
        players.value
    }
}
