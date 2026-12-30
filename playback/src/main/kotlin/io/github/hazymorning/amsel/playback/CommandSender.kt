package io.github.hazymorning.amsel.playback

import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.MaException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Sends one speaker's commands; [scope] outlives the player, so one on its way still goes through. */
internal class CommandSender(
    private val playerId: String,
    private val snapshots: StateFlow<SpeakerSnapshot?>,
    private val commands: SpeakerCommands,
    private val local: LocalOutput?,
    private val onFailed: (CommandFailure) -> Unit,
    private val scope: CoroutineScope,
) {
    /**
     * Done once the speaker reports what [confirm] waits for, or after [timeoutMs]. Asked by something [external], This
     * phone first leaves its group: the speakers in the home hear nothing of it.
     */
    fun send(
        external: Boolean,
        confirm: (SpeakerSnapshot) -> Boolean,
        timeoutMs: Long,
        command: suspend SpeakerCommands.(playerId: String) -> Unit,
    ): ListenableFuture<*> {
        val done = SettableFuture.create<Unit>()
        scope.launch {
            try {
                val sent = send(external, command)
                if (sent) withTimeoutOrNull(timeoutMs) { snapshots.first { it != null && confirm(it) } }
            } finally {
                done.set(Unit)
            }
        }
        return done
    }

    /** For This phone it waits for the join: the server unregisters a disconnected phone's player. */
    private suspend fun send(external: Boolean, command: suspend SpeakerCommands.(playerId: String) -> Unit): Boolean =
        try {
            val id = local?.awaitConnected() ?: playerId
            if (external) commands.leaveGroup(id)
            commands.command(id)
            true
        } catch (e: MaException) {
            // A car presses play each time it connects: a phone with nothing to play makes no message of it.
            val silent = external && e is MaCommandException && e.isNothingToPlay
            if (!silent) onFailed(CommandFailure(playerId, e) { scope.launch { send(external, command) } })
            false
        }

    fun seek(external: Boolean, positionSeconds: Int, step: Boolean) {
        if (!external) return commands.seek(playerId, positionSeconds, step)
        scope.launch { send(external = true) { id -> seek(id, positionSeconds, step) } }
    }
}
