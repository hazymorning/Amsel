package io.github.hazymorning.amsel.app

import android.content.Context
import androidx.annotation.StringRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.QueueOption
import io.github.hazymorning.amsel.api.endlessMixUri
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.ServerExtras
import io.github.hazymorning.amsel.playback.PlaybackTarget
import io.github.hazymorning.amsel.ui.model.ActionsContext
import io.github.hazymorning.amsel.ui.model.ItemAction
import io.github.hazymorning.amsel.ui.model.ItemActionsUiState
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.TrackUi
import io.github.hazymorning.amsel.ui.model.isSong
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

sealed interface ActionTarget {
    val item: MediaUi
    val context: ActionsContext

    data class Media(override val item: MediaUi, override val context: ActionsContext = ActionsContext.Library) :
        ActionTarget

    data class Track(
        val track: TrackUi,
        override val context: ActionsContext = ActionsContext.Library,
        val queueItemId: String? = null,
        val playlistKey: String? = null,
        /** 1-based, as the server numbers a playlist's tracks. */
        val position: Int? = null,
        val playlistName: String? = null,
    ) : ActionTarget {
        override val item: MediaUi =
            MediaUi(track.key, MediaKind.Track, track.title, track.artist, track.art, artistKey = track.artistKey)
    }
}

sealed interface UpNextEdit {
    val queueItemId: String

    data class Remove(override val queueItemId: String) : UpNextEdit

    /** A row the server will not move (it has played) is queued again from [uri]. */
    data class PlayNext(override val queueItemId: String, val uri: String) : UpNextEdit
}

class ItemActionController(
    private val context: Context,
    private val data: DataGraph,
    private val target: StateFlow<PlaybackTarget>,
    private val playing: PlaybackState,
    private val playback: PlaybackController,
    private val playlists: PlaylistEditor,
    private val favorites: FavoritesRepository,
    private val downloading: DownloadController,
    private val messages: MessageController,
    private val scope: CoroutineScope,
) {
    private val marks = PlayedMarks(data, messages, scope)

    private val _upNextEdits =
        MutableSharedFlow<UpNextEdit>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val upNextEdits: SharedFlow<UpNextEdit> = _upNextEdits.asSharedFlow()

    fun state(target: ActionTarget): ItemActionsUiState {
        val extras = data.extras.offered.value
        val playsOn = this.target.value.playerId
        val dynamicQueue = data.speakers.queues.value[playsOn]?.queue?.isDynamic == true
        val all = when (target) {
            is ActionTarget.Media -> ItemActionsUiState.forMedia(
                target.item.copy(favorite = favorites.of(target.item.key, target.item.favorite)),
                // An episode is played from its podcast; it is not pinned on its own.
                pinned = data.home.isPinned(target.item.key).takeIf { target.item.kind != MediaKind.Episode },
                context = target.context,
                download = data.downloads.all.value[target.item.key]?.state,
                extras = extras,
                dynamicQueue = dynamicQueue,
            )

            is ActionTarget.Track -> ItemActionsUiState.forTrack(
                target.track.copy(favorite = favorites.of(target.track.key, target.track.favorite)),
                target.context,
                extras,
                dynamicQueue,
                dj = offersDj(target.track, extras, playsOn != null && !playing.playsDownload(playsOn)),
            )
        }
        // A guest can play but not change the library: those actions are hidden, not refused.
        return if (data.sync.permissions.value.canWriteLibrary) {
            all
        } else {
            all.copy(actions = all.actions - LIBRARY_WRITES)
        }
    }

    fun perform(target: ActionTarget, action: ItemAction, navigator: Navigator) {
        val item = target.item
        val uri = item.key
        val track = target as? ActionTarget.Track
        when (action) {
            ItemAction.Play, ItemAction.Shuffle ->
                playback.play(listOf(uri), shuffle = action == ItemAction.Shuffle, title = item.title)

            ItemAction.PlayNext -> playNext(uri, track?.takeIf { it.context == ActionsContext.UpNext }?.queueItemId)

            ItemAction.AddToUpNext -> playback.play(listOf(uri), option = QueueOption.Add)

            ItemAction.EndlessMix -> playback.play(
                listOf(endlessMixUri(uri)),
                title = context.getString(R.string.endless_mix_of, item.title),
            )

            ItemAction.SimilarSongs -> navigator.open(Route.SimilarSongs(uri, item.title))

            ItemAction.AddToFavorites,
            ItemAction.RemoveFromFavorites,
            ItemAction.AddToPlaylist,
            ItemAction.Bookmarks,
            ItemAction.SleepTimer,
            ItemAction.TransferPlayback,
            ItemAction.Dj,
            ItemAction.PinToHome,
            -> Unit

            ItemAction.Download -> downloading.download(uri)

            ItemAction.CancelDownload, ItemAction.RemoveDownload -> downloading.remove(uri)

            ItemAction.GoToArtist, ItemAction.GoToAuthor ->
                item.artistKey?.let { navigator.open(Route.Artist(it)) }

            ItemAction.GoToAudiobook -> navigator.open(Route.Audiobook(uri))

            ItemAction.GoToPodcast -> item.parentKey?.let { navigator.open(Route.Podcast(it)) }

            ItemAction.MarkFinished, ItemAction.MarkPlayed -> marks.set(item, played = true)

            ItemAction.MarkUnfinished, ItemAction.MarkUnplayed -> marks.set(item, played = false)

            ItemAction.GoToAlbum -> track?.track?.albumKey?.let { navigator.open(Route.Album(it)) }

            ItemAction.RemoveFromUpNext -> track?.queueItemId?.let { _upNextEdits.tryEmit(UpNextEdit.Remove(it)) }

            ItemAction.UnpinFromHome -> changePins(R.string.home_unpinned) { data.home.unpin(uri) }

            ItemAction.RemoveFromPlaylist -> track?.let(playlists::remove)
        }
    }

    fun pin(uri: String, section: String) = changePins(R.string.home_pinned) { data.home.pin(uri, section) }

    fun pinToNew(uri: String, name: String) = changePins(R.string.home_pinned) { data.home.pinToNew(uri, name) }

    // In Up next the song is already queued: Play next moves it, as dragging does, instead of adding it again.
    private fun playNext(uri: String, queued: String?) {
        if (queued == null) return playback.play(listOf(uri), option = QueueOption.Next)
        _upNextEdits.tryEmit(UpNextEdit.PlayNext(queued, uri))
    }

    private fun changePins(@StringRes done: Int, change: suspend () -> Unit) {
        scope.launch {
            try {
                change()
                messages.show(done)
            } catch (e: IOException) {
                messages.show(R.string.home_edit_failed, retry = { changePins(done, change) })
            }
        }
    }

    private companion object {
        val LIBRARY_WRITES = setOf(
            ItemAction.AddToFavorites,
            ItemAction.RemoveFromFavorites,
            ItemAction.AddToPlaylist,
            ItemAction.RemoveFromPlaylist,
            ItemAction.MarkFinished,
            ItemAction.MarkUnfinished,
            ItemAction.MarkPlayed,
            ItemAction.MarkUnplayed,
        )
    }
}

internal fun offersDj(playing: TrackUi, extras: ServerExtras, serverQueue: Boolean): Boolean =
    extras.djHosts.isNotEmpty() && serverQueue && (playing.djBreak || isSong(playing.key))
