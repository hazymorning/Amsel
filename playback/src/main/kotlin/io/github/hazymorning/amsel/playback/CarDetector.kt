package io.github.hazymorning.amsel.playback

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import java.util.concurrent.ConcurrentHashMap

/**
 * Media3 knows a car by package name alone, which any app can take. So a car counts when Android trusts it or its
 * package is a system app under the controller's uid.
 */
@OptIn(UnstableApi::class)
class CarDetector(private val packages: PackageManager) {
    private val checked = ConcurrentHashMap<Int, Boolean>()

    fun isCar(controller: MediaSession.ControllerInfo): Boolean {
        val name = controller.packageName
        if (name !in NAMES) return false
        if (controller.isTrusted) return true
        return checked.getOrPut(controller.uid) { isSystemApp(name, controller.uid) }
    }

    private fun isSystemApp(name: String, uid: Int): Boolean {
        val app = try {
            packages.getApplicationInfo(name, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return false
        }
        return app.uid == uid && (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    }

    private companion object {
        val NAMES = setOf(
            "com.google.android.projection.gearhead",
            "com.android.car.media",
            "com.android.car.carlauncher",
        )
    }
}
