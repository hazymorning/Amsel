package io.github.hazymorning.amsel.widget

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.app.FavoritesRepository
import io.github.hazymorning.amsel.app.OptimisticTransportState
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.SECOND_MS
import io.github.hazymorning.amsel.playback.SpeakerCommands
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class OptimisticWidgetActions(
    private val context: Context,
    private val data: DataGraph,
    private val commands: SpeakerCommands,
    private val optimistic: OptimisticTransportState,
    private val favorites: FavoritesRepository,
    private val scope: CoroutineScope,
) : WidgetActions {
    private class VolumeStep(val size: Int?, val readAtMs: Long)

    @Volatile private var step: VolumeStep? = null
    private var asking: Job? = null

    override fun volumeLimit(): Int = data.prefs.prefs.value?.volumeLimit ?: 0

    override fun volumeStep(level: Int): Int {
        val known = step
        val stale = known == null || SystemClock.elapsedRealtime() - known.readAtMs >= STEP_KEPT_MS
        if (stale && asking?.isActive != true) asking = scope.launch { readVolumeStep() }
        return known?.size ?: serverStep(level)
    }

    /** A refusal (no config.core.read) is kept, leaving the server's ladder; no answer is retried at the next tap. */
    private suspend fun readVolumeStep() {
        val size = try {
            data.session.api.volumeStep()
        } catch (e: MaCommandException) {
            null
        } catch (e: MaException) {
            return
        }
        step = VolumeStep(size, SystemClock.elapsedRealtime())
    }

    override suspend fun nudge(speakerId: String, up: Boolean, shown: Int) =
        showing(speakerId, { optimistic.volume(speakerId, shown) }) {
            if (up) commands.volumeUp(speakerId) else commands.volumeDown(speakerId)
        }

    override suspend fun volume(speakerId: String, level: Int) =
        showing(speakerId, { optimistic.volume(speakerId, level) }) { commands.setVolume(speakerId, level) }

    override fun phoneVolume(up: Boolean) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val direction = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
    }

    override suspend fun shuffle(speakerId: String, on: Boolean) =
        showing(speakerId, { optimistic.shuffle(speakerId, on) }) { commands.setShuffle(speakerId, on) }

    override suspend fun repeat(speakerId: String, mode: RepeatMode) =
        showing(speakerId, { optimistic.repeat(speakerId, mode) }) { commands.setRepeat(speakerId, mode) }

    override fun favourite(uri: String, on: Boolean) = favorites.set(uri, on)

    private suspend fun showing(speakerId: String, show: () -> Unit, send: suspend () -> Unit) {
        show()
        try {
            send()
        } catch (e: MaException) {
            optimistic.clear(speakerId)
            throw e
        }
    }

    private companion object {
        const val STEP_KEPT_MS = 10 * 60 * SECOND_MS
    }
}
