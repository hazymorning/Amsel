package io.github.hazymorning.amsel.app

import android.content.Context
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MaConnectionException
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.Prefs
import io.github.hazymorning.amsel.data.SECOND_MS
import io.github.hazymorning.amsel.data.wholeSeconds
import io.github.hazymorning.amsel.playback.LocalPlayback
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.positionAt
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
sealed interface SleepMode {
    data class Minutes(val minutes: Int) : SleepMode

    /** The end of the chapter that plays, or of the episode or book without chapters. */
    data object EndOfItem : SleepMode
}

/**
 * [mode] is null for a timer set elsewhere. [endsAtMs] is `System.currentTimeMillis` time, null
 * while an end-of-item timer waits for the music to play again.
 */
@Immutable
data class SleepTimerState(val mode: SleepMode?, val endsAtMs: Long?) {
    /** As it goes on elsewhere: its mode and seconds left, null while it waits; nothing once it has run out. */
    internal fun remaining(nowMs: Long): Pair<SleepMode, Int?>? {
        val left = endsAtMs?.let { (it - nowMs).wholeSeconds() } ?: return mode?.let { it to null }
        if (left == 0) return null
        return (mode ?: SleepMode.Minutes((left + 59) / 60)) to left
    }
}

// Kept by the server where it has them, so they stop the music with the phone asleep or the app gone; otherwise this
// phone pauses the speaker while the app runs.
class SleepTimerController(
    context: Context,
    private val data: DataGraph,
    private val playing: PlaybackState,
    private val local: LocalPlayback,
    private val messages: MessageController,
    private val scope: CoroutineScope,
) {
    private class Timer(val state: SleepTimerState) {
        val setAtMs = System.currentTimeMillis()
        var countdown: Job? = null

        @Volatile var onServer = false
    }

    private val sensors = context.getSystemService(SensorManager::class.java)
    private val mine = MutableStateFlow<Map<String, Timer>>(emptyMap())

    val timers: StateFlow<Map<String, SleepTimerState>> =
        combine(mine, data.speakers.players) { mine, players ->
            val server = players.mapNotNull { (id, player) ->
                player.sleepTimerExpiresAt?.let { id to SleepTimerState(null, data.speakers.phoneMillis(it)) }
            }.toMap()
            server + mine.mapValues { it.value.state }
        }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun start() {
        scope.launch {
            // A timer the server ended, or one cleared elsewhere, ends here too.
            data.speakers.players.collect { players ->
                val now = System.currentTimeMillis()
                mine.value.forEach { (id, timer) ->
                    val endsAt = timer.state.endsAtMs ?: return@forEach
                    val reported = now in timer.setAtMs + SERVER_LAG_MS..<endsAt - SERVER_LAG_MS
                    if (timer.onServer && reported && players[id]?.sleepTimerExpiresAt == null) replace(id, null)
                }
            }
        }
        scope.launch {
            combine(mine, data.prefs.prefs) { timers, prefs ->
                timers.values.any { it.state.mode is SleepMode.Minutes } && (prefs ?: Prefs()).sleepShake
            }.distinctUntilChanged().collectLatest { wanted -> if (wanted) sensors.shakes().collect { startOver() } }
        }
        scope.launch { followPlayback() }
    }

    fun set(speakerId: String, mode: SleepMode) {
        val seconds = when (mode) {
            is SleepMode.Minutes -> mode.minutes * SECONDS_PER_MINUTE
            SleepMode.EndOfItem -> itemLeftSec(playing.nowPlaying.value) ?: return
        }
        if (mode is SleepMode.Minutes) scope.launch { data.prefs.setSleepMinutes(mode.minutes) }
        begin(speakerId, mode, seconds)
    }

    /** Play on took the music from [from] to [to]: its timer goes along rather than run on or stop what plays next. */
    fun moved(from: String, to: String) {
        if (from == to) return
        val (mode, seconds) = timers.value[from]?.remaining(System.currentTimeMillis()) ?: return
        clear(from)
        if (seconds == null) replace(to, Timer(SleepTimerState(mode, null))) else begin(to, mode, seconds)
    }

    fun clear(speakerId: String) {
        replace(speakerId, null)
        scope.launch {
            // Another failure comes from an older server, which has no sleep timer.
            if (failureOf { data.session.api.clearSleepTimer(speakerId) } is MaConnectionException) {
                messages.show(R.string.sleep_failed, retry = { clear(speakerId) })
            }
        }
    }

    // A start counts only against the speaker's state when last seen in a loaded list, so music that already played
    // when the app opened is not one.
    private suspend fun followPlayback() {
        var seen: Pair<String, Boolean>? = null
        combine(playing.nowPlaying, data.speakers.players, ::Pair).collect { (now, players) ->
            val id = playing.speaker.value.id
            if (id !in players && !playing.playsDownload(id)) {
                seen = null
                return@collect
            }
            val isPlaying = now?.isPlaying == true
            val startedNow = isPlaying && seen == (id to false)
            seen = id to isPlaying
            val prefs = data.prefs.prefs.value
            val free = mine.value[id] == null && players[id]?.sleepTimerExpiresAt == null
            if (startedNow && free && prefs?.sleepOnPlay == true) set(id, SleepMode.Minutes(prefs.sleepMinutes))
            if (now != null) followItem(id, now)
        }
    }

    private fun followItem(speakerId: String, now: NowPlayingUi) {
        val timer = mine.value[speakerId]?.state ?: return
        if (timer.mode != SleepMode.EndOfItem) return
        if (!now.isPlaying) {
            if (timer.endsAtMs != null) {
                replace(speakerId, Timer(SleepTimerState(SleepMode.EndOfItem, null)))
                // An older server has no timer to clear; on a paused speaker it would stop nothing.
                scope.launch { orNullOnFailure { data.session.api.clearSleepTimer(speakerId) } }
            }
            return
        }
        val left = itemLeftSec(now) ?: return
        val expected = System.currentTimeMillis() + left * SECOND_MS
        if (timer.endsAtMs == null || abs(expected - timer.endsAtMs) > DRIFT_MS) {
            begin(speakerId, SleepMode.EndOfItem, left)
        }
    }

    private fun begin(speakerId: String, mode: SleepMode, seconds: Int) {
        val endsAt = System.currentTimeMillis() + seconds * SECOND_MS
        val timer = Timer(SleepTimerState(mode, endsAt))
        timer.countdown = scope.launch(start = CoroutineStart.LAZY) {
            // A download playing here is this phone's alone: the server would time the silent stream.
            timer.onServer = !playing.playsDownload(speakerId) &&
                failureOf { data.session.api.setSleepTimer(speakerId, seconds) } == null
            val fadeMs = (data.prefs.prefs.value ?: Prefs()).sleepFadeSec * SECOND_MS
            delay(endsAt - fadeMs - System.currentTimeMillis())
            val fade = SleepFade(endsAt, fadeMs)
            if (playing.playsDownload(speakerId)) {
                fade.download(local)
            } else {
                fade.speaker(data, speakerId, endsItself = timer.onServer)
            }
            mine.update { if (it[speakerId] === timer) it - speakerId else it }
        }
        replace(speakerId, timer)
    }

    private fun replace(speakerId: String, timer: Timer?) {
        val before = mine.getAndUpdate { if (timer != null) it + (speakerId to timer) else it - speakerId }
        before[speakerId]?.countdown?.cancel()
        timer?.countdown?.start()
    }

    private fun startOver() = mine.value.forEach { (id, timer) ->
        val mode = timer.state.mode
        if (mode is SleepMode.Minutes) set(id, mode)
    }

    private fun itemLeftSec(now: NowPlayingUi?): Int? {
        if (now == null || !now.spoken) return null
        val position = now.positionAt(SystemClock.elapsedRealtime())
        val chapter = if (now.hasChapters) now.chapters.lastOrNull { it.startMs <= position } else null
        val left = ((chapter?.endMs ?: now.durationMs) - position) / now.speed.coerceAtLeast(MIN_SPEED)
        return (left / SECOND_MS).toInt().takeIf { it > 0 }
    }

    private companion object {
        const val SECONDS_PER_MINUTE = 60
        const val SERVER_LAG_MS = 10_000L
        const val DRIFT_MS = 4_000L
        const val MIN_SPEED = 0.25f
    }
}
