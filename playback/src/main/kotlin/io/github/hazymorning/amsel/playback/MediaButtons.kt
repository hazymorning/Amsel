package io.github.hazymorning.amsel.playback

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.annotation.OptIn
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import co.touchlab.kermit.Logger

/**
 * The keys of a headset, a car or another app, for This phone; Media3 would carry them out as Amsel's own. A book or an
 * episode they step through by seconds: a chapter step from a double tap or a pocket loses the place.
 */
@OptIn(UnstableApi::class)
internal class MediaButtons(private val external: ExternalRequestHandler) {
    private val main = Handler(Looper.getMainLooper())
    private var tapped: Runnable? = null

    fun handle(caller: MediaSession.ControllerInfo, intent: Intent): Boolean {
        val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
        val byAndroid = caller.controllerVersion == MediaSession.ControllerInfo.LEGACY_CONTROLLER_VERSION
        // Media3 hands on an own press through Android while its controller is not connected yet: its caller is Amsel.
        if (OwnPress.isMarked(intent) || (byAndroid && caller.uid == Process.myUid())) return false
        // A headset's double click skips forward. A key that starts the service has to play at once.
        val taps = byAndroid && key.keyCode in TAPS
        val press = (if (taps) ::tap else pressOf(key.keyCode)) ?: return false
        if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
            log.i { "Pressed outside Amsel: ${KeyEvent.keyCodeToString(key.keyCode)}" }
            if (!taps) tapped?.run()
            press()
        }
        return true
    }

    private fun pressOf(keyCode: Int): (() -> Unit)? = when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY -> external::play
        in TAPS -> external::playOrPause
        KeyEvent.KEYCODE_MEDIA_PAUSE -> sending(Player::pause)
        KeyEvent.KEYCODE_MEDIA_STOP -> sending(Player::stop)
        KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> sending { it.skipForward() }
        KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> sending { it.skipBack() }
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> sending(Player::seekForward)
        KeyEvent.KEYCODE_MEDIA_REWIND -> sending(Player::seekBack)
        else -> null
    }

    private fun sending(command: (Player) -> Unit): () -> Unit = { external.send(command) }

    private fun tap() {
        val first = tapped
        if (first != null) {
            main.removeCallbacks(first)
            tapped = null
            external.send { it.skipForward() }
            return
        }
        val single = object : Runnable {
            override fun run() {
                main.removeCallbacks(this)
                tapped = null
                external.playOrPause()
            }
        }
        tapped = single
        main.postDelayed(single, ViewConfiguration.getDoubleTapTimeout().toLong())
    }

    private companion object {
        val log = Logger.withTag("Playback")
        val TAPS = setOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK)
    }
}

private fun Player.skipForward() = if (isCommandAvailable(Player.COMMAND_SEEK_FORWARD)) seekForward() else seekToNext()

private fun Player.skipBack() = if (isCommandAvailable(Player.COMMAND_SEEK_BACK)) seekBack() else seekToPrevious()
