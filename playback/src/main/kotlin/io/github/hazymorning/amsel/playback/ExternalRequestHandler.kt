package io.github.hazymorning.amsel.playback

import android.content.pm.PackageManager
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaSession
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A speaker in the home obeys only Amsel itself. What a car, a headset, a watch, the assistant or another app asks for
 * is This phone's: a car presses play by itself each time it connects, wherever the chosen speaker stands.
 */
@OptIn(UnstableApi::class)
class ExternalRequestHandler internal constructor(
    packages: PackageManager,
    private val graph: PlaybackGraph,
    private val held: StateFlow<PlaybackTarget?>,
    private val standIn: MediaItem,
    private val scope: CoroutineScope,
    private val session: () -> MediaSession?,
) {
    private val controllers = ExternalControllerDetector(packages)

    /** Whether it is not Amsel that asks the session's player just now. */
    val asking: Boolean get() = isExternal(session()?.controllerForCurrentRequest)

    fun isExternal(controller: MediaSession.ControllerInfo?): Boolean = controllers.isExternal(controller)

    fun play() = onPhone(starts = true, ::start)

    fun playOrPause() = onPhone(starts = true) { if (Util.shouldShowPlayButton(it)) start(it) else it.pause() }

    /** For anything but a start: with This phone silent behind the chosen speaker there is nothing to do. */
    fun send(command: (Player) -> Unit) = onPhone(starts = false, command)

    private fun onPhone(starts: Boolean, command: (Player) -> Unit) {
        if (held.value?.isPhone != true) {
            val taken = starts || graph.phoneAudible.value
            log.i { "Asked from outside: " + if (taken) "This phone is chosen" else "not for a speaker" }
            if (!taken) return
        }
        // Posted: the session's player must not be swapped from within a request to it.
        scope.launch(Dispatchers.Main) { if (holdPhone()) session()?.player?.let(command) }
    }

    /** False when the session did not get This phone in time. */
    suspend fun holdPhone(): Boolean {
        graph.selectPhone()
        withTimeoutOrNull(SWAP_WAIT_MS) { held.first { it?.isPhone == true } }
        return held.value?.isPhone == true
    }

    // With Amsel closed until just now the player has nothing to show yet, and Android ends a service that came to the
    // front without a notification.
    private fun start(player: Player) {
        if (player.currentMediaItem == null) player.setMediaItem(standIn)
        Util.handlePlayButtonAction(player)
    }

    private companion object {
        val log = Logger.withTag("Playback")
        const val SWAP_WAIT_MS = 5_000L
    }
}
