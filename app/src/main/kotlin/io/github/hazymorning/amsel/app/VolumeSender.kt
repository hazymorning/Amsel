package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.failureOf
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Sends a slider's levels one at a time, of each speaker only the latest. */
internal class VolumeSender(
    scope: CoroutineScope,
    private val send: suspend (playerId: String, level: Int) -> Unit,
    private val onFailed: (playerId: String, level: Int, error: MaException) -> Unit,
) {
    private val wanted = ConcurrentHashMap<String, Int>()
    private val nudge = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (unit in nudge) {
                while (true) {
                    val (id, level) = wanted.entries.firstOrNull()?.toPair() ?: break
                    wanted.remove(id, level)
                    failureOf { send(id, level) }?.let { onFailed(id, level, it) }
                    delay(SEND_EVERY_MS)
                }
            }
        }
    }

    fun set(playerId: String, level: Int) {
        wanted[playerId] = level
        nudge.trySend(Unit)
    }

    private companion object {
        const val SEND_EVERY_MS = 150L
    }
}
