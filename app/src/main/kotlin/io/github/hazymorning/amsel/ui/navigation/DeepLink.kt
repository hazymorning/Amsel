package io.github.hazymorning.amsel.ui.navigation

import android.net.Uri
import androidx.core.net.toUri

/**
 * Opened by launcher shortcuts and widgets (third-party ones such as KWGT too): keep them stable, and declare each in
 * the manifest's intent filter.
 */
enum class DeepLink(private val host: String) {
    Search("search"),

    /** Opens once the speaker reports what plays; with nothing playing, Home stays. */
    NowPlaying("now-playing"),

    Speakers("speakers"),

    UpNext("up-next"),

    Group("group"),
    ;

    val link: Uri get() = "amsel://$host".toUri()

    companion object {
        fun of(uri: Uri?): DeepLink? {
            if (uri == null || !uri.scheme.equals("amsel", ignoreCase = true)) return null
            return entries.firstOrNull { it.host.equals(uri.host, ignoreCase = true) }
        }
    }
}
