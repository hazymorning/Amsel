package io.github.hazymorning.amsel.data.downloads

import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.api.AUDIOBOOKSHELF
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.orNullOnFailure
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DownloadState {
    /** Queued; or waiting for Wi-Fi ([forWifi]) or for any network ([offline]). */
    data class Waiting(val forWifi: Boolean = false, val offline: Boolean = false) : DownloadState

    data class Running(val done: Long, val total: Long) : DownloadState {
        val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    /** A null [reason]: reading or writing failed while online, most likely a full phone. */
    data class Failed(val reason: AbsException.Reason?) : DownloadState

    data object Done : DownloadState
}

data class Download(val manifest: DownloadManifest, val state: DownloadState)

interface NetworkState {
    val online: StateFlow<Boolean>
    val unmetered: StateFlow<Boolean>
}

/** Keyed by Music Assistant uri. One download runs at a time, in the order asked. */
class DownloadRepository(
    private val abs: AbsClient,
    private val store: DownloadStore,
    private val network: NetworkState,
    private val wifiOnly: StateFlow<Boolean>,
    /** With its provider mappings, which hold the Audiobookshelf id. */
    private val itemAt: suspend (String) -> MediaItem?,
    private val onWork: () -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val task = DownloadTask(abs, store)
    private val _all = MutableStateFlow<Map<String, Download>>(emptyMap())

    val all: StateFlow<Map<String, Download>> = _all.asStateFlow()

    /** In bytes; what has just been removed no longer counts, though its files may still be on their way out. */
    val used: Flow<Long> = all.map { it.values.map(Download::manifest) }.distinctUntilChanged()
        .map { kept -> kept.sumOf { store.used(it.uri) } }.flowOn(Dispatchers.IO)

    fun load() {
        val stored = store.all().associate {
            it.uri to Download(it, if (it.complete) DownloadState.Done else DownloadState.Waiting())
        }
        _all.update { stored + it }
        resume()
    }

    fun resume() {
        if (all.value.values.any { it.state is DownloadState.Waiting || it.state is DownloadState.Running }) onWork()
    }

    enum class Added { Yes, SignInFirst, NotFromAudiobookshelf, NotFound, NotSaved }

    /** A failed download resumes from its manifest; Music Assistant is asked only for a new one. */
    suspend fun add(uri: String): Added {
        if (abs.account.value == null) return Added.SignInFirst
        val known = all.value[uri]
        if (known != null && known.state !is DownloadState.Failed) return Added.Yes
        val manifest = known?.manifest ?: run {
            val item = orNullOnFailure { itemAt(uri) } ?: return Added.NotFound
            val stub = stubFor(uri, item) ?: return Added.NotFromAudiobookshelf
            try {
                store.save(stub)
            } catch (e: IOException) {
                return Added.NotSaved
            }
            stub
        }
        _all.update { it + (uri to Download(manifest, DownloadState.Waiting())) }
        onWork()
        return Added.Yes
    }

    fun remove(uri: String) {
        _all.update { it - uri }
        store.remove(uri)
    }

    fun clear() = all.value.keys.forEach(::remove)

    /** Null until the download is complete. */
    fun manifest(uri: String): DownloadManifest? = all.value[uri]?.manifest?.takeIf { it.complete }

    fun progress(uri: String): LocalProgress? = store.progress(uri)

    fun saveProgress(uri: String, progress: LocalProgress) = store.saveProgress(uri, progress)

    fun file(uri: String, file: DownloadFile) = store.file(uri, file)

    fun cover(uri: String) = store.cover(uri).takeIf { it.isFile }

    suspend fun work() {
        try {
            while (true) {
                val uri = all.value.entries.firstOrNull { it.value.state is DownloadState.Waiting }?.key ?: break
                runUntilRemoved(uri)
                // Removed while it ran: delete what it wrote after the removal.
                if (uri !in all.value) store.remove(uri)
            }
        } finally {
            // Stopped with the service: what ran waits for the next start.
            for ((uri, download) in all.value) {
                if (download.state is DownloadState.Running) show(uri, DownloadState.Waiting())
            }
        }
    }

    private suspend fun runUntilRemoved(uri: String) = coroutineScope {
        val download = launch { run(uri) }
        val removal = launch {
            all.first { uri !in it }
            download.cancel()
        }
        download.join()
        removal.cancel()
    }

    private suspend fun run(uri: String) {
        var attempt = 0
        while (true) {
            awaitNetwork(uri)
            val reason = try {
                return download(uri)
            } catch (e: IOException) {
                log.w(e) { "A download stopped, attempt $attempt" }
                when {
                    e is AbsException -> e.reason

                    // A connection cut mid-file, which the retry resumes, or a full phone.
                    network.online.value -> null

                    else -> AbsException.Reason.Unreachable
                }
            }
            if (reason !in PASSING || attempt == RETRIES) return show(uri, DownloadState.Failed(reason))
            delay(RETRY_MS shl attempt++)
        }
    }

    private suspend fun download(uri: String) {
        val stub = all.value[uri]?.manifest ?: return
        val manifest = if (stub.files.isEmpty()) task.plan(stub).also(::keep) else stub
        task.cover(manifest)
        val total = manifest.bytes
        var before = 0L
        var shown = -1L
        for (file in manifest.files) {
            task.fetch(manifest, file) { bytes ->
                val done = before + bytes
                if (done - shown >= SHOW_EVERY || done == total) {
                    shown = done
                    show(uri, DownloadState.Running(done, total))
                }
            }
            before += file.size
        }
        keep(manifest.copy(complete = true))
        show(uri, DownloadState.Done)
    }

    private fun keep(manifest: DownloadManifest) {
        store.save(manifest)
        change(manifest.uri) { it.copy(manifest = manifest) }
    }

    private fun show(uri: String, state: DownloadState) = change(uri) { it.copy(state = state) }

    private inline fun change(uri: String, how: (Download) -> Download) =
        _all.update { downloads -> downloads[uri]?.let { downloads + (uri to how(it)) } ?: downloads }

    private suspend fun awaitNetwork(uri: String) {
        combine(network.online, network.unmetered, wifiOnly) { online, unmetered, onlyWifi ->
            when {
                !online -> DownloadState.Waiting(offline = true)
                onlyWifi && !unmetered -> DownloadState.Waiting(forWifi = true)
                else -> null
            }
        }.first { waiting ->
            if (waiting != null && all.value[uri]?.state !is DownloadState.Running) show(uri, waiting)
            waiting == null
        }
    }

    private fun stubFor(uri: String, item: MediaItem): DownloadManifest? {
        val mapping = item.audiobookshelf ?: return null
        val episode = item.mediaType == MediaType.PodcastEpisode.api
        // An episode's id there is "<podcast id> <episode id>".
        val ids = mapping.itemId.split(' ')
        if (episode && ids.size != 2) return null
        return DownloadManifest(
            uri = uri,
            absItemId = ids.first(),
            absEpisodeId = ids.getOrNull(1)?.takeIf { episode },
            title = item.name,
            author = item.subtitle,
            mediaType = item.mediaType,
            durationSec = item.duration?.toDouble() ?: 0.0,
            addedAt = now(),
        )
    }

    private companion object {
        val log = Logger.withTag("Downloads")
        const val RETRIES = 6
        const val RETRY_MS = 2_000L
        const val SHOW_EVERY = 512L * 1024
        val PASSING = setOf(null, AbsException.Reason.Unreachable, AbsException.Reason.Server)
    }
}

private val MediaItem.audiobookshelf get() = providerMappings.firstOrNull { it.providerDomain == AUDIOBOOKSHELF }

val MediaItem.downloadable: Boolean
    get() = audiobookshelf != null &&
        (mediaType == MediaType.Audiobook.api || mediaType == MediaType.PodcastEpisode.api)
