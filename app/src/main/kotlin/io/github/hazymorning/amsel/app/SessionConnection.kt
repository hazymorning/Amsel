package io.github.hazymorning.amsel.app

import android.content.ComponentName
import android.content.Context
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.hazymorning.amsel.playback.PlaybackService
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

internal class SessionConnection(private val context: Context) {
    private val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    private val future = MediaController.Builder(context, token).buildAsync()

    /** Waits until connected; null where the session refuses or the connection was released. */
    suspend fun controller(): MediaController? {
        if (!future.isDone) {
            suspendCancellableCoroutine { waiting ->
                future.addListener({ waiting.resume(Unit) }, context.mainExecutor)
            }
        }
        return try {
            future.get()
        } catch (e: ExecutionException) {
            null
        } catch (e: CancellationException) {
            null
        }
    }

    fun release() = MediaController.releaseFuture(future)
}
