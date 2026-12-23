package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.PlayerQueue

/** The server sends time only on jumps and drift, so the UI extrapolates at the queue's speed while playing. */
data class PositionAnchor(val seconds: Double, val atElapsedMs: Long)

/**
 * While [seeking], [position] is the target, not moving, until the server reports it there. While [resting], the queue
 * is held paused at [position], and a report that it plays lags behind the pause.
 */
data class QueueState(
    val queue: PlayerQueue,
    val position: PositionAnchor,
    val seeking: Boolean = false,
    val resting: Boolean = false,
) {
    val isPlaying: Boolean get() = queue.isPlaying && !resting

    fun secondsAt(nowMs: Long): Double {
        if (seeking || !isPlaying) return position.seconds
        return position.seconds + (nowMs - position.atElapsedMs).coerceAtLeast(0).inSeconds() * queue.speed
    }
}
