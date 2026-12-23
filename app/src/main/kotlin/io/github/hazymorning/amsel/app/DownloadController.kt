package io.github.hazymorning.amsel.app

import android.content.Context
import android.text.format.Formatter
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.downloads.AbsClient
import io.github.hazymorning.amsel.data.downloads.AbsException
import io.github.hazymorning.amsel.data.downloads.Download
import io.github.hazymorning.amsel.data.downloads.DownloadManifest
import io.github.hazymorning.amsel.data.downloads.DownloadRepository
import io.github.hazymorning.amsel.data.downloads.DownloadRepository.Added
import io.github.hazymorning.amsel.data.downloads.DownloadState
import io.github.hazymorning.amsel.data.unlessStorageFull
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.DownloadMark
import io.github.hazymorning.amsel.ui.model.MediaUi
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ItemDownloadState(
    val state: DownloadState? = null,
    val manifest: DownloadManifest? = null,
    val cover: File? = null,
)

class DownloadController(
    private val context: Context,
    private val downloads: DownloadRepository,
    private val abs: AbsClient,
    private val messages: MessageController,
    private val scope: CoroutineScope,
) {
    /** Lists leave a stopped download unmarked; its page says why. */
    val marks: StateFlow<Map<String, DownloadMark>> = downloads.all.map { all ->
        all.mapNotNull { (uri, download) ->
            when (download.state) {
                DownloadState.Done -> uri to DownloadMark.Done
                is DownloadState.Waiting, is DownloadState.Running -> uri to DownloadMark.Coming
                is DownloadState.Failed -> null
            }
        }.toMap()
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, emptyMap())

    init {
        scope.launch {
            var before = downloads.all.value
            downloads.all.collect { now ->
                for ((uri, download) in now) {
                    val state = download.state
                    if (state is DownloadState.Failed && state != before[uri]?.state) failed(download.manifest, state)
                }
                before = now
            }
        }
    }

    fun download(uri: String) {
        val retry = { download(uri) }
        scope.launch {
            when (downloads.add(uri)) {
                Added.Yes, Added.SignInFirst -> Unit
                Added.NotFromAudiobookshelf -> messages.show(R.string.download_not_abs)
                Added.NotSaved -> messages.show(R.string.download_not_saved, retry = retry)
                Added.NotFound -> messages.show(PlaybackR.string.error_not_connected, retry = retry)
            }
        }
    }

    val rows: Flow<List<MediaUi>> = downloads.all.map { all ->
        all.values.sortedByDescending { it.manifest.addedAt }.map(::row)
    }.flowOn(Dispatchers.IO)

    fun of(uri: String): Flow<ItemDownloadState> = downloads.all.map { all ->
        val manifest = downloads.manifest(uri)
        ItemDownloadState(all[uri]?.state, manifest, manifest?.let { downloads.cover(uri) })
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    fun remove(uri: String) {
        scope.launch { downloads.remove(uri) }
    }

    fun resume() {
        scope.launch { downloads.resume() }
    }

    suspend fun signIn(address: String, username: String, password: String): AbsException.Reason? {
        try {
            abs.signIn(address, username, password)
        } catch (e: AbsException) {
            return e.reason
        } catch (e: IOException) {
            return AbsException.Reason.Server
        }
        downloads.all.value.filterValues { it.state == DownloadState.Failed(AbsException.Reason.SignedOut) }
            .keys.forEach(::download)
        return null
    }

    /** Keeps the downloads: they play without the account, which only new ones need. */
    fun signOut() {
        scope.launch {
            try {
                abs.signOut()
            } catch (e: IOException) {
                messages.show(R.string.settings_sign_out_failed, retry = ::signOut)
            }
        }
    }

    private fun row(download: Download): MediaUi {
        val manifest = download.manifest
        val res = context.resources
        val line = when (val state = download.state) {
            is DownloadState.Running -> res.getString(R.string.downloading_percent, (state.fraction * PERCENT).toInt())

            is DownloadState.Waiting -> res.getString(
                when {
                    state.offline -> PlaybackR.string.download_waiting_network
                    state.forWifi -> PlaybackR.string.download_waiting_wifi
                    else -> R.string.download_waiting
                },
            )

            is DownloadState.Failed -> res.getString(R.string.download_stopped)

            DownloadState.Done ->
                listOfNotNull(manifest.author, Formatter.formatShortFileSize(context, manifest.bytes))
                    .joinToString(DOT_SEPARATOR)
        }
        return MediaUi(
            key = manifest.uri,
            kind = manifest.kind,
            title = manifest.title,
            subtitle = line,
            art = downloads.cover(manifest.uri)?.art(),
            downloadable = true,
        )
    }

    private suspend fun failed(manifest: DownloadManifest, state: DownloadState.Failed) {
        val title = manifest.title
        val retry = { download(manifest.uri) }
        when (state.reason) {
            AbsException.Reason.SignedOut -> {
                unlessStorageFull { abs.signOut() }
                messages.show(R.string.download_failed_signed_out, title)
            }

            AbsException.Reason.NotFound -> messages.show(R.string.download_failed_gone, title)

            AbsException.Reason.Refused -> messages.show(R.string.download_failed_refused, title)

            AbsException.Reason.Unreachable,
            AbsException.Reason.BadAddress,
            AbsException.Reason.Certificate,
            AbsException.Reason.HttpsFailed,
            -> messages.show(R.string.download_failed_unreachable, title, retry)

            // No Retry: it cannot work from this network, and the message says why.
            AbsException.Reason.AwayFromHome -> messages.show(R.string.download_failed_away, title)

            AbsException.Reason.WrongLogin, AbsException.Reason.Server ->
                messages.show(R.string.download_failed_server, title, retry)

            null -> messages.show(R.string.download_failed_space, title, retry)
        }
    }
}

private const val PERCENT = 100
