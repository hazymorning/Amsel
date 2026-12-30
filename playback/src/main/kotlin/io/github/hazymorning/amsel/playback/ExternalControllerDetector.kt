package io.github.hazymorning.amsel.playback

import android.content.pm.PackageManager
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession

/**
 * Amsel's own controllers are its screens, its widgets and its media card, which System UI shows. Everything else is
 * external: a car, a headset, a watch, the assistant, another app.
 */
@OptIn(UnstableApi::class)
internal class ExternalControllerDetector(private val packages: PackageManager) {
    /** Compared by uid, as a phone maker's card can run in System UI under a name of its own. */
    private val systemUi: Int? by lazy {
        try {
            packages.getPackageUid(SYSTEM_UI, PackageManager.MATCH_SYSTEM_ONLY)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /** A request that names no [controller] is external too. */
    fun isExternal(controller: MediaSession.ControllerInfo?): Boolean =
        controller == null || (controller.uid != Process.myUid() && controller.uid != systemUi)

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
    }
}
