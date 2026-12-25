package io.github.hazymorning.amsel.playback

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ConcatenatingMediaSource2
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import io.github.hazymorning.amsel.data.downloads.DownloadFile
import io.github.hazymorning.amsel.data.downloads.DownloadManifest
import io.github.hazymorning.amsel.data.inMs
import java.io.File

@OptIn(UnstableApi::class)
internal fun downloadExoPlayer(context: Context): ExoPlayer = ExoPlayer.Builder(context)
    .setLooper(Looper.getMainLooper())
    .setAudioAttributes(
        AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
        true,
    )
    .setHandleAudioBecomingNoisy(true)
    .setWakeMode(C.WAKE_MODE_LOCAL)
    .setSeekBackIncrementMs(SKIP_BACK_MS)
    .setSeekForwardIncrementMs(SKIP_FORWARD_MS)
    // Media3 would report each playback to Android's media metrics; Amsel reports nothing.
    .setUsePlatformDiagnostics(false)
    .build()

/** A book or an episode plays as one item, however many files it has. */
@OptIn(UnstableApi::class)
internal fun downloadSource(
    manifest: DownloadManifest,
    cover: Uri?,
    fileOf: (DownloadFile) -> File,
): ConcatenatingMediaSource2 {
    val metadata = MediaMetadata.Builder()
        .setTitle(manifest.title)
        .setArtist(manifest.author)
        .setArtworkUri(cover)
        .setDurationMs(manifest.durationSec.inMs())
        .setMediaType(media3Type(manifest.mediaType, browsable = false))
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .build()
    val source = ConcatenatingMediaSource2.Builder()
        .setMediaItem(MediaItem.Builder().setMediaId(manifest.uri).setMediaMetadata(metadata).build())
    val files = ProgressiveMediaSource.Factory(FileDataSource.Factory())
    for (file in manifest.files) {
        val part = files.createMediaSource(MediaItem.fromUri(Uri.fromFile(fileOf(file))))
        source.add(part, file.durationSec.inMs().coerceAtLeast(1))
    }
    return source.build()
}

/** Previous and next step through the chapters. */
@OptIn(UnstableApi::class)
internal class ChapterPlayer(
    player: Player,
    private val chapterStarts: () -> List<Long>,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    /** What a car or the assistant picks, which is no file to play here. */
    private val onPicked: (items: List<MediaItem>, startIndex: Int) -> Unit,
) : ForwardingPlayer(player) {
    override fun getAvailableCommands(): Player.Commands {
        val commands = super.getAvailableCommands().buildUpon()
        if (chapterStarts().size >= 2) commands.addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS)
        return commands.build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun play() = onPlay()

    override fun pause() = onPause()

    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) = onPicked(mediaItems, 0)

    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) =
        onPicked(mediaItems, startIndex)

    override fun seekToNext() {
        ChapterNavigation.nextStart(chapterStarts(), currentPosition)?.let(::seekTo)
    }

    override fun seekToPrevious() {
        val restartMs = RemotePlayer.MA_RESTART_THRESHOLD_MS
        seekTo(ChapterNavigation.previousStart(chapterStarts(), currentPosition, restartMs) ?: 0)
    }
}
