package io.github.hazymorning.amsel.ui.screens.library

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.navigation.Arrangeable
import io.github.hazymorning.amsel.ui.navigation.OrderedToggles
import kotlinx.serialization.Serializable

/** Declaration order is the default: [Downloads] first, so offline it is in view, not scrolled off the chips. */
@Serializable
enum class LibraryKind(
    override val id: String,
    val type: MediaType?,
    @StringRes override val label: Int,
    @DrawableRes override val icon: Int,
    @StringRes val whenEmpty: Int,
    val covers: Boolean = false,
) : Arrangeable {
    Downloads("downloads", null, R.string.downloads, R.drawable.ic_download, R.string.library_empty_downloads),
    Playlists(
        "playlists",
        MediaType.Playlist,
        PlaybackR.string.playlists,
        R.drawable.ic_playlist,
        R.string.library_empty_playlists,
    ),
    Albums(
        "albums",
        MediaType.Album,
        PlaybackR.string.albums,
        R.drawable.ic_album,
        R.string.library_empty_albums,
        covers = true,
    ),
    Artists(
        "artists",
        MediaType.Artist,
        PlaybackR.string.artists,
        R.drawable.ic_artist,
        R.string.library_empty_artists,
    ),
    Radio(
        "radio",
        MediaType.Radio,
        R.string.radio,
        R.drawable.ic_radio,
        R.string.library_empty_radio,
        covers = true,
    ),
    Audiobooks(
        "audiobooks",
        MediaType.Audiobook,
        PlaybackR.string.audiobooks,
        R.drawable.ic_audiobook,
        R.string.library_empty_audiobooks,
        covers = true,
    ),
    Podcasts(
        "podcasts",
        MediaType.Podcast,
        PlaybackR.string.podcasts,
        R.drawable.ic_podcast,
        R.string.library_empty_podcasts,
        covers = true,
    ),
    ;

    /** Playlists, albums and artists always count: their empty page says where music is added. */
    fun isHeld(held: Set<MediaType>, downloads: Boolean): Boolean = when (this) {
        Downloads -> downloads
        Audiobooks, Podcasts, Radio -> type in held
        else -> true
    }

    companion object {
        val Default: OrderedToggles<LibraryKind> = OrderedToggles(entries, entries.toSet())

        val AlwaysHeld: List<LibraryKind> = entries.filter { it.isHeld(emptySet(), downloads = false) }

        fun arrangement(tokens: List<String>?): OrderedToggles<LibraryKind> {
            val stored = OrderedToggles.of(tokens, entries, Default)
            return if (stored.shown.isEmpty()) stored.copy(shown = setOf(stored.order.first())) else stored
        }
    }
}

fun libraryKinds(arranged: List<LibraryKind>, held: Set<MediaType>, downloads: Boolean): List<LibraryKind> =
    arranged.filter { it.isHeld(held, downloads) }.ifEmpty { arranged }
