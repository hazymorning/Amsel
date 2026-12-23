package io.github.hazymorning.amsel.ui.model

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.ImageUrls
import io.github.hazymorning.amsel.api.Listening
import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.api.listening
import io.github.hazymorning.amsel.data.wholeSeconds
import io.github.hazymorning.amsel.playback.positionAt

/**
 * [mosaic]: a smart playlist's grid of album covers. [quarters]: four album covers drawn two by two, for an item
 * without a picture.
 */
@Immutable
data class ArtRef(val base: String, val mosaic: Boolean = false, val quarters: List<ArtRef> = emptyList()) {
    fun sized(px: Int): String = if (base.startsWith("file:")) base else ImageUrls.sized(base, px)
}

/** Radio, Track and Episode have no page: a tap plays them. */
enum class MediaKind(@StringRes val word: Int, @DrawableRes val icon: Int) {
    Album(R.string.kind_album, R.drawable.ic_album),
    Artist(R.string.kind_artist, R.drawable.ic_artist),
    Playlist(R.string.kind_playlist, R.drawable.ic_playlist),
    Track(R.string.kind_song, R.drawable.ic_track),
    Radio(R.string.radio, R.drawable.ic_radio),
    Audiobook(R.string.kind_audiobook, R.drawable.ic_audiobook),
    Podcast(R.string.kind_podcast, R.drawable.ic_podcast),
    Episode(R.string.kind_episode, R.drawable.ic_podcast),
}

val MediaKind.spoken: Boolean
    get() = this == MediaKind.Audiobook || this == MediaKind.Episode

/** [key] is the item's uri. */
@Immutable
data class MediaUi(
    val key: String,
    val kind: MediaKind,
    val title: String,
    val subtitle: String? = null,
    val art: ArtRef? = null,
    val favorite: Boolean = false,
    val resumeMs: Long? = null,
    val durationSec: Int? = null,
    val parentKey: String? = null,
    val fullyPlayed: Boolean = false,
    /** An album's first artist, or a book's author. */
    val artistKey: String? = null,
    /** A book or episode from Audiobookshelf, the only source downloads can come from. */
    val downloadable: Boolean = false,
    /** A playlist the server fills anew each time it plays: already a mix, so no endless mix is made of it. */
    val dynamic: Boolean = false,
) {
    val listened: Listening? get() = listening(durationSec, resumeMs, fullyPlayed)
}

fun List<MediaUi>.twoLines(): Boolean = any { !it.subtitle.isNullOrBlank() }

@Composable
@ReadOnlyComposable
fun MediaUi.secondLine(): String = subtitle?.takeIf { it.isNotBlank() } ?: LocalResources.current.getString(kind.word)

/**
 * [number] counts from 1 as the list shows it; [position] is the `start_item` that starts the item here, null when none
 * does.
 */
@Immutable
data class ChapterUi(val number: Int, val title: String, val startMs: Long, val endMs: Long, val position: String?) {
    val durationSec: Int get() = (endMs - startMs).wholeSeconds()
}

/** [newEpisodes]: the server keeps a newest-episodes row, 2.11 on. */
@Immutable
data class SpokenWord(val books: Boolean = false, val podcasts: Boolean = false, val newEpisodes: Boolean = false)

@Immutable
data class TrackUi(
    val key: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val art: ArtRef? = null,
    val durationSec: Int = 0,
    val number: Int? = null,
    val favorite: Boolean = false,
    val albumKey: String? = null,
    val artistKey: String? = null,
    val djBreak: Boolean = false,
)

@Immutable
data class SpeakerUi(
    val id: String,
    val name: String,
    val isPhone: Boolean = false,
    val song: String? = null,
    val artist: String? = null,
    val isPlaying: Boolean = false,
    val available: Boolean = true,
    val others: Int = 0,
    /** 0 to 100; null for This phone and for a speaker without volume control. */
    val volume: Int? = null,
)

@get:DrawableRes
val SpeakerUi.glyph: Int
    get() = if (isPhone) R.drawable.ic_phone else R.drawable.ic_speaker

fun SpeakerUi.displayName(resources: Resources): String =
    if (isPhone) resources.getString(R.string.this_phone) else name

@Composable
@ReadOnlyComposable
fun SpeakerUi.displayName(): String = displayName(LocalResources.current)

@Immutable
data class NowPlayingUi(
    val title: String,
    val artist: String,
    val album: String? = null,
    val art: ArtRef? = null,
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val positionAtMs: Long = 0,
    val isPlaying: Boolean = false,
    /** Shown as playing while a seek or a play is under way: the position holds until the speaker reports. */
    val arriving: Boolean = false,
    /** Previous and next together: Music Assistant allows both or neither. */
    val canSkip: Boolean = true,
    val canSeek: Boolean = true,
    val shuffle: Boolean = false,
    /** A mix the server keeps filling always shuffles, so it is false there. */
    val canShuffle: Boolean = true,
    val repeat: RepeatMode = RepeatMode.Off,
    val speaker: SpeakerUi,
    val volume: Int? = null,
    val albumKey: String? = null,
    val artistKey: String? = null,
    val key: String? = null,
    val kind: MediaKind = MediaKind.Track,
    val favorite: Boolean = false,
    /** The playback speed set in Music Assistant, at which the position moves. */
    val speed: Float = 1f,
    val chapters: List<ChapterUi> = emptyList(),
    val parentKey: String? = null,
    val fullyPlayed: Boolean = false,
    val downloadable: Boolean = false,
    /** The playing endless mix's seed ("Blue Hour"), blank when unnamed; null when no mix plays. */
    val mix: String? = null,
    val djBreak: Boolean = false,
) {
    val runs: Boolean get() = isPlaying && !arriving

    val spoken: Boolean get() = kind.spoken

    val likeable: Boolean get() = !spoken && !djBreak

    /** One chapter would be the whole item. */
    val hasChapters: Boolean get() = chapters.size >= 2

    @get:StringRes
    val nextLabel: Int get() = if (hasChapters) R.string.player_next_chapter else R.string.next

    @get:StringRes
    val previousLabel: Int get() = if (hasChapters) R.string.player_previous_chapter else R.string.previous

    /** Null where the heart is hidden: no write access, a book or episode, the DJ, nothing named yet. */
    fun heart(canWrite: Boolean): Boolean? = favorite.takeIf { canWrite && likeable && key != null }
}

@Composable
@ReadOnlyComposable
fun NowPlayingUi.byline(): String {
    val resources = LocalResources.current
    if (djBreak) return resources.getString(R.string.dj)
    return artist.ifBlank { album.orEmpty() }.ifBlank {
        resources.getString(if (key == null) R.string.player_loading else kind.word)
    }
}

@Composable
@ReadOnlyComposable
fun NowPlayingUi.sourceLine(): String? {
    val resources = LocalResources.current
    return when {
        mix == null -> album?.let { resources.getString(R.string.player_from, it) }
        mix.isBlank() -> resources.getString(R.string.endless_mix)
        else -> resources.getString(R.string.endless_mix_of, mix)
    }
}

@Immutable
data class QueueItemUi(val id: String, val track: TrackUi, val isCurrent: Boolean = false)

fun NowPlayingUi.positionAt(nowMs: Long): Long =
    positionAt(positionMs, positionAtMs, nowMs, runs, speed.toDouble(), durationMs)

fun NowPlayingUi.chapterAt(positionMs: Long): Int? =
    if (hasChapters) chapters.lastOrNull { it.startMs <= positionMs }?.number else null

const val DOT_SEPARATOR = " · "

enum class DownloadMark { Coming, Done }
