package io.github.hazymorning.amsel.playback

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.annotation.OptIn
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaSession

/**
 * Earbuds and remotes step through a book or an episode by seconds: a chapter step from a double tap or a pocket
 * loses the place. The notification's own chapter buttons come here too, on Android 12 and older, and stay.
 */
@OptIn(UnstableApi::class)
internal class MediaButtons(private val main: Handler = Handler(Looper.getMainLooper())) {
    private var tapped: Runnable? = null

    /** False leaves [intent] to Media3. */
    fun handle(session: MediaSession, caller: MediaSession.ControllerInfo, intent: Intent): Boolean {
        val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
        val player = session.player
        if (!player.isCommandAvailable(Player.COMMAND_SEEK_BACK)) return false
        if (session.isMediaNotificationController(caller)) return false
        val down = key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0
        when (key.keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> if (down) player.seekForward()

            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> if (down) player.seekBack()

            // Media3 makes a headset's double click a chapter step: here it skips forward.
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> {
                val legacy = caller.controllerVersion == MediaSession.ControllerInfo.LEGACY_CONTROLLER_VERSION
                if (!legacy || key.repeatCount != 0) return false
                if (down) tap(player)
            }

            else -> return false
        }
        return true
    }

    private fun tap(player: Player) {
        val first = tapped
        if (first != null) {
            main.removeCallbacks(first)
            tapped = null
            player.seekForward()
            return
        }
        val single = Runnable {
            tapped = null
            Util.handlePlayPauseButtonAction(player)
        }
        tapped = single
        main.postDelayed(single, ViewConfiguration.getDoubleTapTimeout().toLong())
    }
}
