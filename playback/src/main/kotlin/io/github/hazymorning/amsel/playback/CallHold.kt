package io.github.hazymorning.amsel.playback

import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.annotation.RequiresApi
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A call can outlast the session's idle close, which would drop the phone and its queue, so the music could not
 * resume: the session stays open until the call ends, also when the music does not resume (Android 12 and later).
 */
internal class CallHold(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onChange: (inCall: Boolean) -> Unit,
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var held = false
    private var callEnd: Job? = null

    fun startIfInCall() {
        if (audio.mode in CALL_MODES) hold(true)
    }

    fun end() = hold(false)

    @Synchronized
    private fun hold(hold: Boolean) {
        if (held == hold) return
        held = hold
        onChange(hold)
        callEnd?.cancel()
        if (hold && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            callEnd = scope.launch {
                audio.modes(context.mainExecutor).first { it == AudioManager.MODE_NORMAL }
                end()
            }
        }
    }

    private companion object {
        val CALL_MODES =
            setOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun AudioManager.modes(executor: Executor): Flow<Int> = callbackFlow {
    val listener = AudioManager.OnModeChangedListener { trySend(it) }
    addOnModeChangedListener(executor, listener)
    send(mode)
    awaitClose { removeOnModeChangedListener(listener) }
}
