package io.github.hazymorning.amsel.playback

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ResultReceiver
import android.view.KeyEvent
import androidx.media3.session.MediaSession

/** Asks [session] as Android passes on what other apps and the system ask, with the caller's own name and uid. */
internal class SystemSession(session: MediaSession) {
    private val callbacks: Any = session.implementation()
        .field("sessionLegacyStub").field("sessionCompat").field("impl").field("sessionFwk").field("mCbStub")

    /** Where Android 11 and older sends a key for the session once Amsel is closed. */
    val uri: Uri = requireNotNull(
        MediaSession::class.java.getDeclaredMethod("getUri").apply { isAccessible = true }.invoke(session),
    ) as Uri

    fun play(packageName: String, uid: Int) = ask("onPlay", packageName, uid)

    fun playItem(packageName: String, uid: Int, mediaId: String) =
        askFor("onPlayFromMediaId", packageName, uid, mediaId)

    fun playSearch(packageName: String, uid: Int, query: String) = askFor("onPlayFromSearch", packageName, uid, query)

    fun pause(packageName: String, uid: Int) = ask("onPause", packageName, uid)

    fun key(packageName: String, uid: Int, keyCode: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val intent = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, keyCode))
            method(
                "onMediaButton",
                String::class.java,
                Int::class.java,
                Int::class.java,
                Intent::class.java,
                Int::class.java,
                ResultReceiver::class.java,
            ).invoke(callbacks, packageName, PID, uid, intent, 0, null)
        }
    }

    private fun ask(request: String, packageName: String, uid: Int) {
        method(request, String::class.java, Int::class.java, Int::class.java).invoke(callbacks, packageName, PID, uid)
    }

    private fun askFor(request: String, packageName: String, uid: Int, what: String) {
        method(
            request,
            String::class.java,
            Int::class.java,
            Int::class.java,
            String::class.java,
            Bundle::class.java,
        ).invoke(callbacks, packageName, PID, uid, what, Bundle.EMPTY)
    }

    private fun method(name: String, vararg types: Class<*>) =
        callbacks.javaClass.getDeclaredMethod(name, *types).apply { isAccessible = true }

    companion object {
        const val PID = 4_711

        private fun MediaSession.implementation(): Any = requireNotNull(
            MediaSession::class.java.getDeclaredMethod("getImpl").apply { isAccessible = true }.invoke(this),
        )

        private fun Any.field(name: String): Any {
            var type: Class<*>? = javaClass
            while (type != null) {
                val field = type.declaredFields.firstOrNull { it.name == name }
                if (field != null) return requireNotNull(field.apply { isAccessible = true }.get(this))
                type = type.superclass
            }
            throw NoSuchFieldException(name)
        }
    }
}
