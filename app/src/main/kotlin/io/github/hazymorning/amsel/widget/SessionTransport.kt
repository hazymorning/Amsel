package io.github.hazymorning.amsel.widget

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import io.github.hazymorning.amsel.app.SessionConnection
import io.github.hazymorning.amsel.playback.PlaybackService

/** Through Amsel's own session, so its rules apply (a book's 30 s skips). */
internal class SessionTransport(
    private val context: Context,
    wakeSession: () -> Unit,
    private val showPlaying: (Boolean) -> Unit,
) : PlayerTransport(wakeSession, showPlaying) {
    override suspend fun play() {
        showPlaying(true)
        val press = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setClass(context, PlaybackService::class.java)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        try {
            ContextCompat.startForegroundService(context, press)
        } catch (e: IllegalStateException) {
            // Refused so long after the tap: the widget goes back to what the speaker reports.
        }
    }

    override suspend fun withPlayer(use: suspend (Player) -> Unit) {
        val session = SessionConnection(context)
        try {
            session.controller()?.let { use(it) }
        } finally {
            session.release()
        }
    }
}
