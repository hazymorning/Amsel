package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.orNullOnFailure

/** Turns times on the server's clock into the phone's. */
internal class ServerClock(private val elapsedRealtime: () -> Long) {
    // Server clock minus phone clock, in seconds.
    @Volatile private var skew = 0.0

    suspend fun read(from: MaApi) {
        skew = orNullOnFailure { (from.serverTime() ?: epochSeconds()) - epochSeconds() } ?: 0.0
    }

    fun phoneMillis(serverSeconds: Double): Long = (serverSeconds - skew).inMs()

    // [updated] is on the server's clock.
    fun anchor(seconds: Double, updated: Double?, playing: Boolean, speed: Double): PositionAnchor {
        val drift = if (playing && updated != null) epochSeconds() + skew - updated else 0.0
        return PositionAnchor(seconds + drift.coerceIn(0.0, MAX_DRIFT_S) * speed, elapsedRealtime())
    }

    private fun epochSeconds(): Double = System.currentTimeMillis().inSeconds()

    private companion object {
        const val MAX_DRIFT_S = 6 * 3600.0
    }
}
