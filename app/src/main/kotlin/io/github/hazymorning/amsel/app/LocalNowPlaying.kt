package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.data.downloads.DownloadManifest
import io.github.hazymorning.amsel.data.inMs
import io.github.hazymorning.amsel.playback.LocalPlaybackState
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.ChapterUi
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import java.io.File

internal fun LocalPlaybackState.nowPlaying(speaker: SpeakerUi): NowPlayingUi = NowPlayingUi(
    title = manifest.title,
    artist = manifest.author.orEmpty(),
    art = cover?.let { ArtRef(it.toString()) },
    durationMs = manifest.durationMs,
    positionMs = positionMs,
    positionAtMs = atMs,
    isPlaying = playing,
    canShuffle = false,
    speaker = speaker,
    key = manifest.uri,
    kind = manifest.kind,
    chapters = manifest.chapterList(),
    downloadable = true,
)

fun File.art(): ArtRef = ArtRef("file://$absolutePath")

val DownloadManifest.kind: MediaKind
    get() = if (mediaType == MediaType.PodcastEpisode.api) MediaKind.Episode else MediaKind.Audiobook

val DownloadManifest.durationMs: Long get() = durationSec.inMs()

fun DownloadManifest.chapterList(): List<ChapterUi> {
    val sorted = chapters.sortedBy { it.startSec }
    return sorted.mapIndexed { i, chapter ->
        val startMs = chapter.startSec.inMs()
        val endMs = chapter.endSec.inMs().takeIf { it > startMs }
            ?: sorted.getOrNull(i + 1)?.startSec?.inMs()
            ?: durationMs
        ChapterUi(i + 1, chapter.title.trim(), startMs, endMs, position = null)
    }
}
