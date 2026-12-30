package io.github.hazymorning.amsel.playback

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.data.NetworkKey
import io.github.hazymorning.amsel.data.downloads.AbsClient
import io.github.hazymorning.amsel.data.downloads.DownloadManifest
import io.github.hazymorning.amsel.data.downloads.DownloadRepository
import io.github.hazymorning.amsel.data.downloads.LocalProgress
import io.github.hazymorning.amsel.data.inMs
import io.github.hazymorning.amsel.data.inSeconds
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class LocalPlaybackState(
    val manifest: DownloadManifest,
    val positionMs: Long,
    val atMs: Long,
    val playing: Boolean,
    val cover: Uri?,
)

@OptIn(UnstableApi::class)
class LocalPlayback(
    private val context: Context,
    private val downloads: DownloadRepository,
    private val abs: AbsClient,
    network: StateFlow<NetworkKey?>,
    private val scope: CoroutineScope,
    /** Plays on This phone through the server. */
    private val playStream: (PlayRequest) -> Unit,
) {
    private var exo: ExoPlayer? = null
    private val saves = DownloadProgressSync(
        scope + Dispatchers.Main.immediate,
        network,
        ::place,
        keep = { downloads.saveProgress(it.manifest.uri, it.progress) },
        send = { (manifest, progress) ->
            abs.saveProgress(
                manifest.absItemId,
                manifest.absEpisodeId,
                progress.seconds,
                manifest.durationSec,
                progress.finished,
            )
        },
    )

    private var cover: Uri? = null

    /** Looks up where the loaded item starts; until then its place is unknown and nothing of it is saved. */
    private var resuming: Job? = null

    private var startWhenResumed = false

    /** Car and voice picks wait for play(), as in [RemotePlayer]. */
    private var picked: PlayRequest? = null
    private val _now = MutableStateFlow<LocalPlaybackState?>(null)

    val now: StateFlow<LocalPlaybackState?> = _now.asStateFlow()

    private val chapterPlayer by lazy {
        ChapterPlayer(
            loadedPlayer(),
            chapterStarts = { _now.value?.manifest?.chapters.orEmpty().map { it.startSec.inMs() }.sorted() },
            onPlay = ::playFromSession,
            onPause = ::pause,
            onPicked = { items, startIndex -> picked = items.toPlayRequest(queueId = "", startIndex) },
        )
    }

    /** What controls the loaded download, null while none is loaded. */
    val player: Flow<Player?> = now.map { if (it == null) null else chapterPlayer }.distinctUntilChanged()

    init {
        // A download removed while it plays, also by signing out, stops; its place is not written again.
        scope.launch(Dispatchers.Main.immediate) {
            downloads.all.collect { all -> _now.value?.let { if (it.manifest.uri !in all) release() } }
        }
    }

    /** [startMs] null resumes from the newer of this phone's and Audiobookshelf's place. */
    fun play(uri: String, startMs: Long? = null) {
        val manifest = downloads.manifest(uri) ?: return
        val exo = loadedPlayer()
        if (_now.value?.manifest?.uri != uri) {
            val art = downloads.cover(uri)?.let(Uri::fromFile)
            val source = try {
                downloadSource(manifest, art) { downloads.file(uri, it) }
            } catch (e: IOException) {
                // A manifest saved before file names were checked may name a file outside its folder.
                return
            }
            if (_now.value != null) {
                saves.save(send = true)
                saves.stop()
            }
            resuming?.cancel()
            cover = art
            exo.playWhenReady = false
            exo.setMediaSource(source)
            exo.prepare()
            publish(manifest)
            if (startMs == null) return resume(manifest)
        } else if (resuming != null && startMs == null) {
            startWhenResumed = true
            return
        }
        resuming?.cancel()
        resuming = null
        startMs?.let(exo::seekTo)
        Util.handlePlayButtonAction(exo)
    }

    private fun resume(manifest: DownloadManifest) {
        startWhenResumed = true
        resuming = scope.launch(Dispatchers.Main) {
            exo?.seekTo(resumeAt(manifest))
            resuming = null
            if (startWhenResumed) Util.handlePlayButtonAction(exo)
        }
    }

    private fun playFromSession() {
        val request = picked.also { picked = null }
        val loaded = _now.value?.manifest?.uri ?: return
        if (request == null || request.uris == listOf(loaded)) return play(loaded)
        stop()
        playStream(request)
    }

    fun pause() {
        picked = null
        startWhenResumed = false
        exo?.pause()
    }

    fun setVolume(volume: Float) {
        exo?.volume = volume.coerceIn(0f, 1f)
    }

    fun stop() {
        saves.save(send = true)
        release()
    }

    fun stopDownloadPlayback() {
        if (now.value != null) scope.launch(Dispatchers.Main) { stop() }
    }

    private fun release() {
        picked = null
        resuming?.cancel()
        resuming = null
        val exo = exo ?: return
        saves.stop()
        _now.value = null
        exo.stop()
        exo.clearMediaItems()
        exo.volume = 1f
    }

    private fun loadedPlayer(): ExoPlayer = exo ?: downloadExoPlayer(context).also { player ->
        exo = player
        player.addListener(
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    _now.value?.manifest?.let(::publish)
                    if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) saves.playing(player.isPlaying)
                }

                override fun onPlayerError(error: PlaybackException) =
                    Logger.withTag("Downloads").w(error) { "A download does not play: ${error.errorCodeName}" }
            },
        )
    }

    private fun publish(manifest: DownloadManifest) {
        val exo = exo ?: return
        _now.value = LocalPlaybackState(
            manifest,
            exo.currentPosition,
            SystemClock.elapsedRealtime(),
            exo.isPlaying,
            cover,
        )
    }

    private suspend fun resumeAt(manifest: DownloadManifest): Long {
        val local = withContext(Dispatchers.IO) { downloads.progress(manifest.uri) }
        val remote = withContext(Dispatchers.IO) {
            withTimeoutOrNull(REMOTE_WAIT_MS) {
                try {
                    abs.progress(manifest.absItemId, manifest.absEpisodeId)
                } catch (e: IOException) {
                    null
                }
            }
        }
        val (seconds, finished) = when {
            remote != null && remote.lastUpdate > (local?.updatedAt ?: 0) -> remote.currentTime to remote.isFinished
            local != null -> local.seconds to local.finished
            else -> 0.0 to false
        }
        return if (finished) 0 else seconds.inMs()
    }

    private fun place(): DownloadPosition? {
        if (resuming != null) return null
        val exo = exo ?: return null
        val manifest = _now.value?.manifest ?: return null
        val seconds = exo.currentPosition.inSeconds()
        val finished = exo.playbackState == Player.STATE_ENDED
        return DownloadPosition(manifest, LocalProgress(seconds, System.currentTimeMillis(), finished))
    }

    private companion object {
        const val REMOTE_WAIT_MS = 3_000L
    }
}
