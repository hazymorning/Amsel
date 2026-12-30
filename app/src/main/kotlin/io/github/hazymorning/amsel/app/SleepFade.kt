package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.api.withMembers
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.playback.LocalPlayback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** From [fadeMs] before [endsAt] the music fades, then stops; its volume comes back after. */
internal class SleepFade(private val endsAt: Long, private val fadeMs: Long) {
    private val left: Long get() = (endsAt - System.currentTimeMillis()).coerceAtLeast(0)

    suspend fun download(local: LocalPlayback) = withContext(Dispatchers.Main) {
        try {
            fade { share -> local.setVolume(share) }
            local.pause()
        } finally {
            local.setVolume(1f)
        }
    }

    /**
     * With [endsItself] the server's own timer stops the speaker. The timer was set at home, so it ends there as asked,
     * with the phone on the road too.
     */
    suspend fun speaker(data: DataGraph, speakerId: String, endsItself: Boolean) =
        data.speakerAccess.askedAtHome { fadeOut(data, speakerId, endsItself) }

    private suspend fun fadeOut(data: DataGraph, speakerId: String, endsItself: Boolean) {
        val api = data.session.api
        val players = data.speakers.players.value
        val from = players[speakerId]?.takeIf { it.hasVolume && fadeMs > 0 }?.volume
        val members = players.withMembers(speakerId).mapNotNull { player ->
            player.volumeLevel?.let { player.playerId to it }
        }
        try {
            fade { share -> if (from != null) orNullOnFailure { api.setVolume(speakerId, (from * share).toInt()) } }
            if (!endsItself) orNullOnFailure { api.pause(speakerId) }
            delay(RESTORE_AFTER_MS)
        } finally {
            if (from != null) {
                withContext(NonCancellable) {
                    // A group fades as one but comes back member by member: scaled down to nearly nothing, its balance
                    // would be lost.
                    if (members.size > 1) {
                        members.forEach { (id, level) -> orNullOnFailure { api.setOwnVolume(id, level) } }
                    } else {
                        orNullOnFailure { api.setVolume(speakerId, from) }
                    }
                }
            }
        }
    }

    private suspend fun fade(volume: suspend (share: Float) -> Unit) {
        while (fadeMs > 0) {
            val share = left.toFloat() / fadeMs
            volume(share)
            if (share == 0f) return
            delay(FADE_STEP_MS)
        }
    }

    private companion object {
        const val FADE_STEP_MS = 500L
        const val RESTORE_AFTER_MS = 3_000L
    }
}
