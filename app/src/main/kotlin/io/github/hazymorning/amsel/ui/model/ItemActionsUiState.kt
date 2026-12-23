package io.github.hazymorning.amsel.ui.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.isEndlessMix
import io.github.hazymorning.amsel.data.ServerExtras
import io.github.hazymorning.amsel.data.downloads.DownloadState

enum class ItemAction(@StringRes val label: Int, @DrawableRes val icon: Int) {
    Play(R.string.play, R.drawable.ic_play),
    Shuffle(R.string.shuffle, R.drawable.ic_shuffle),
    PlayNext(R.string.player_action_play_next, R.drawable.ic_play_next),
    AddToUpNext(R.string.player_action_add_to_up_next, R.drawable.ic_queue),
    EndlessMix(R.string.endless_mix, R.drawable.ic_mix),
    AddToFavorites(R.string.player_action_add_favorite, R.drawable.ic_favorite),
    RemoveFromFavorites(R.string.player_action_remove_favorite, R.drawable.ic_favorite),
    AddToPlaylist(R.string.add_to_playlist, R.drawable.ic_playlist_add),
    GoToArtist(R.string.player_action_go_to_artist, R.drawable.ic_artist),
    GoToAlbum(R.string.player_action_go_to_album, R.drawable.ic_album),
    SimilarSongs(R.string.player_action_similar_songs, R.drawable.ic_similar),
    RemoveFromUpNext(R.string.player_action_remove_from_up_next, R.drawable.ic_remove),
    RemoveFromPlaylist(R.string.player_action_remove_from_playlist, R.drawable.ic_remove),
    PinToHome(R.string.home_action_pin, R.drawable.ic_pin),
    UnpinFromHome(R.string.home_action_unpin, R.drawable.ic_unpin),
    MarkFinished(R.string.player_action_mark_finished, R.drawable.ic_played),
    MarkUnfinished(R.string.player_action_mark_unfinished, R.drawable.ic_unplayed),
    MarkPlayed(R.string.player_action_mark_played, R.drawable.ic_played),
    MarkUnplayed(R.string.player_action_mark_unplayed, R.drawable.ic_unplayed),
    GoToAuthor(R.string.player_action_go_to_author, R.drawable.ic_artist),
    GoToAudiobook(R.string.player_action_go_to_audiobook, R.drawable.ic_audiobook),
    GoToPodcast(R.string.player_action_go_to_podcast, R.drawable.ic_podcast),
    Bookmarks(R.string.bookmarks, R.drawable.ic_bookmark),
    Download(R.string.download, R.drawable.ic_download),
    CancelDownload(R.string.download_cancel, R.drawable.ic_download_stop),
    RemoveDownload(R.string.download_remove, R.drawable.ic_remove),
    SleepTimer(R.string.sleep_timer, R.drawable.ic_sleep),
    TransferPlayback(R.string.player_transfer, R.drawable.ic_speaker),
    Dj(R.string.dj, R.drawable.ic_dj),
}

enum class ActionsContext { Library, UpNext, EditablePlaylist, NowPlaying, Page }

fun ownPage(own: Boolean): ActionsContext = if (own) ActionsContext.Page else ActionsContext.Library

@Immutable
data class ItemActionsUiState(
    val title: String,
    val subtitle: String? = null,
    val art: ArtRef? = null,
    val kind: MediaKind = MediaKind.Track,
    val actions: List<ItemAction> = emptyList(),
    val djBreak: Boolean = false,
) {
    companion object {
        /**
         * In Up next, Remove replaces Add. A DJ break is no song: it keeps only Up next's removal and Now Playing's
         * speaker rows.
         */
        fun forTrack(
            track: TrackUi,
            context: ActionsContext,
            extras: ServerExtras,
            dynamicQueue: Boolean,
            dj: Boolean,
        ) = ItemActionsUiState(
            title = track.title,
            subtitle = listOfNotNull(track.artist, track.album).joinToString(DOT_SEPARATOR),
            art = track.art,
            kind = MediaKind.Track,
            djBreak = track.djBreak,
            actions = buildList {
                if (context == ActionsContext.NowPlaying) addAll(if (dj) PLAYBACK + ItemAction.Dj else PLAYBACK)
                if (track.djBreak) {
                    if (context == ActionsContext.UpNext) add(ItemAction.RemoveFromUpNext)
                    return@buildList
                }
                // In Up next, Play next moves the row, which any queue allows.
                if (context == ActionsContext.UpNext) {
                    add(ItemAction.PlayNext)
                } else {
                    addAll(queueActions(track.key, dynamicQueue))
                }
                if (extras.mix && seedsMix(track.key)) add(ItemAction.EndlessMix)
                add(if (track.favorite) ItemAction.RemoveFromFavorites else ItemAction.AddToFavorites)
                add(ItemAction.AddToPlaylist)
                if (track.artistKey != null) add(ItemAction.GoToArtist)
                if (track.albumKey != null) add(ItemAction.GoToAlbum)
                if (extras.similarSongs && isSong(track.key)) add(ItemAction.SimilarSongs)
                if (context == ActionsContext.UpNext) add(ItemAction.RemoveFromUpNext)
                if (context == ActionsContext.EditablePlaylist) add(ItemAction.RemoveFromPlaylist)
            },
        )

        fun forMedia(
            item: MediaUi,
            pinned: Boolean?,
            context: ActionsContext,
            download: DownloadState?,
            extras: ServerExtras,
            dynamicQueue: Boolean,
        ) = ItemActionsUiState(
            title = item.title,
            subtitle = item.subtitle,
            art = item.art,
            kind = item.kind,
            actions = buildList {
                val nowPlaying = context == ActionsContext.NowPlaying
                if (nowPlaying) addAll(PLAYBACK)
                // In a list a tap opens the page, so the sheet offers Play and Shuffle; a page has its own.
                if (context == ActionsContext.Library && item.kind in STARTED_WHOLE) {
                    add(ItemAction.Play)
                    add(ItemAction.Shuffle)
                }
                if (item.kind != MediaKind.Audiobook && item.kind != MediaKind.Podcast) {
                    addAll(queueActions(item.key, dynamicQueue))
                }
                if (extras.mix && !item.dynamic && seedsMix(item.key)) add(ItemAction.EndlessMix)
                when (item.kind) {
                    MediaKind.Audiobook ->
                        add(if (item.fullyPlayed) ItemAction.MarkUnfinished else ItemAction.MarkFinished)

                    MediaKind.Episode ->
                        add(if (item.fullyPlayed) ItemAction.MarkUnplayed else ItemAction.MarkPlayed)

                    else -> Unit
                }
                if (item.kind.spoken) addAll(downloadActions(item, download))
                if (item.kind != MediaKind.Episode) {
                    add(if (item.favorite) ItemAction.RemoveFromFavorites else ItemAction.AddToFavorites)
                }
                if (item.kind == MediaKind.Album) {
                    add(ItemAction.AddToPlaylist)
                    if (item.artistKey != null) add(ItemAction.GoToArtist)
                }
                if (item.kind == MediaKind.Audiobook) {
                    if (nowPlaying) add(ItemAction.GoToAudiobook)
                    if (item.artistKey != null) add(ItemAction.GoToAuthor)
                }
                if (item.kind == MediaKind.Episode && item.parentKey != null) add(ItemAction.GoToPodcast)
                if (extras.similarSongs && isSong(item.key)) add(ItemAction.SimilarSongs)
                if (item.kind in SPOKEN) add(ItemAction.Bookmarks)
                if (pinned != null) add(if (pinned) ItemAction.UnpinFromHome else ItemAction.PinToHome)
            },
        )
    }
}

private fun downloadActions(item: MediaUi, download: DownloadState?): List<ItemAction> = when (download) {
    null -> listOfNotNull(ItemAction.Download.takeIf { item.downloadable })
    is DownloadState.Failed -> listOf(ItemAction.Download, ItemAction.RemoveDownload)
    DownloadState.Done -> listOf(ItemAction.RemoveDownload)
    is DownloadState.Waiting, is DownloadState.Running -> listOf(ItemAction.CancelDownload)
}

/**
 * A mix the server keeps filling inserts only a song as Play next; anything else becomes one more source of the mix.
 */
private fun queueActions(key: String, dynamicQueue: Boolean): List<ItemAction> = when {
    !dynamicQueue -> listOf(ItemAction.PlayNext, ItemAction.AddToUpNext)
    isSong(key) -> listOf(ItemAction.PlayNext)
    else -> emptyList()
}

/** By the uri's type, not [MediaKind], which shows unlisted types (a stream, a DJ break) as Track. */
internal fun isSong(key: String): Boolean = ItemUri.parse(key)?.mediaType == MediaType.Track.api

/** A mix's own uri names a playlist, but a mix seeds no mix of its own. */
private fun seedsMix(key: String): Boolean = ItemUri.parse(key)?.mediaType in MIX_SEEDS && !isEndlessMix(key)

private val MIX_SEEDS = setOf(MediaType.Track, MediaType.Album, MediaType.Artist, MediaType.Playlist).map { it.api }

private val PLAYBACK = listOf(ItemAction.SleepTimer, ItemAction.TransferPlayback)

private val SPOKEN = setOf(MediaKind.Audiobook, MediaKind.Episode, MediaKind.Podcast)

private val STARTED_WHOLE = setOf(MediaKind.Album, MediaKind.Playlist, MediaKind.Artist)
