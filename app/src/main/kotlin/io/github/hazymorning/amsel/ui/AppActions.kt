package io.github.hazymorning.amsel.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.net.toUri
import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.ui.model.MediaUi

class AppActions(
    private val context: Context,
    private val graph: AppGraph,
    private val sheet: MutableState<AppSheet?>,
    private val askNotifications: () -> Unit,
) {
    fun open(next: AppSheet) {
        sheet.value = next
    }

    /** Without an Audiobookshelf account, the sign-in sheet downloads [item] itself after signing in. */
    fun beforeDownload(item: MediaUi): AppSheet? {
        if (graph.data.abs.account.value == null) return AppSheet.AbsSignIn(item)
        askNotifications()
        return null
    }

    fun download(item: MediaUi) {
        val first = beforeDownload(item)
        if (first != null) open(first) else graph.downloading.download(item.key)
    }

    fun more(target: ActionTarget) = open(AppSheet.Actions(target))

    fun like(item: MediaUi, liked: Boolean) {
        graph.favorites.set(item.key, liked)
        if (liked) graph.hints.liked(item) { open(AppSheet.Playlists(item.key)) } else graph.hints.unliked(item)
    }

    fun openWebUi() {
        graph.data.session.address.value?.let { openLink(it.toString()) }
    }

    fun openLink(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (e: ActivityNotFoundException) {
            graph.messages.show(R.string.error_no_browser)
        }
    }
}

val LocalAppActions = staticCompositionLocalOf<AppActions> { error("AppActions not provided") }
