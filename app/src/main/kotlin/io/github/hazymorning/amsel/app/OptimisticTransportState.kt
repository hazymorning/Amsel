package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.positionAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Taps show at once: the speaker's report comes back only later. A request stands until reported or timed out, so a
// lost command falls back to the speaker's own state.
internal class OptimisticTransportState(
    private val scope: CoroutineScope,
    private val elapsedRealtime: () -> Long,
    private val timeoutMs: Long,
    private val volumeTimeoutMs: Long,
) {
    /** In the order they show: a pause stops the position of the item skipped to. */
    enum class Control { Item, Shuffle, Repeat, Volume, Playing }

    class Request(
        val untilMs: Long,
        val isReported: (NowPlayingUi) -> Boolean,
        val show: (NowPlayingUi) -> NowPlayingUi,
    )

    private val _pending = MutableStateFlow<Map<String, Map<Control, Request>>>(emptyMap())

    val pending: StateFlow<Map<String, Map<Control, Request>>> = _pending.asStateFlow()

    /**
     * A play shows as playing at once, but its position stands until the speaker reports that it plays, so the seek
     * line never runs ahead of the sound.
     */
    fun playing(playerId: String, on: Boolean) {
        val at = elapsedRealtime()
        ask(playerId, Control.Playing, timeoutMs, { it.isPlaying == on }) { shown ->
            when {
                shown.isPlaying == on -> shown

                on -> shown.copy(isPlaying = true, arriving = true)

                else -> shown.copy(
                    isPlaying = false,
                    arriving = false,
                    positionMs = shown.positionAt(at),
                    positionAtMs = at,
                )
            }
        }
    }

    fun shuffle(playerId: String, on: Boolean) =
        ask(playerId, Control.Shuffle, timeoutMs, { it.shuffle == on }) { it.copy(shuffle = on) }

    fun repeat(playerId: String, mode: RepeatMode) =
        ask(playerId, Control.Repeat, timeoutMs, { it.repeat == mode }) { it.copy(repeat = mode) }

    fun volume(playerId: String, level: Int) =
        ask(playerId, Control.Volume, volumeTimeoutMs, { it.volume == null || it.volume == level }) { shown ->
            shown.copy(volume = shown.volume?.let { level })
        }

    fun item(playerId: String, next: NowPlayingUi) {
        val at = elapsedRealtime()
        ask(playerId, Control.Item, timeoutMs, { it.key == next.key && it.title == next.title }) { shown ->
            next.copy(
                isPlaying = shown.isPlaying,
                arriving = shown.isPlaying,
                canSkip = shown.canSkip,
                canSeek = shown.canSeek,
                shuffle = shown.shuffle,
                repeat = shown.repeat,
                speaker = shown.speaker,
                volume = shown.volume,
                positionAtMs = at,
            )
        }
    }

    fun clear(playerId: String) = _pending.update { it - playerId }

    fun settle(playerId: String, reported: NowPlayingUi) =
        keep { id, request -> id != playerId || !request.isReported(reported) }

    fun overlay(reported: NowPlayingUi, pending: Map<Control, Request>?): NowPlayingUi =
        Control.entries.mapNotNull { pending?.get(it) }.fold(reported) { shown, request -> request.show(shown) }

    private fun ask(
        playerId: String,
        control: Control,
        lifetimeMs: Long,
        isReported: (NowPlayingUi) -> Boolean,
        show: (NowPlayingUi) -> NowPlayingUi,
    ) {
        val request = Request(elapsedRealtime() + lifetimeMs, isReported, show)
        _pending.update { it + (playerId to it[playerId].orEmpty() + (control to request)) }
        scope.launch {
            delay(lifetimeMs)
            keep { _, other -> other.untilMs > request.untilMs }
        }
    }

    private fun keep(isPending: (playerId: String, Request) -> Boolean) = _pending.update { all ->
        all.mapValues { (id, requests) -> requests.filterValues { isPending(id, it) } }.filterValues { it.isNotEmpty() }
    }
}
