package io.github.hazymorning.amsel.playback

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import io.github.hazymorning.amsel.data.downloads.DownloadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** [playerId] is null while This phone has no id yet. */
data class PlaybackTarget(val playerId: String?, val isPhone: Boolean)

@OptIn(UnstableApi::class)
interface PlaybackGraph {
    val target: StateFlow<PlaybackTarget>

    /**
     * The selected speaker, or This phone while its music goes on and the selected speaker shows nothing, so what is
     * heard can be paused.
     */
    val sessionTarget: StateFlow<PlaybackTarget>

    val phoneAudible: StateFlow<Boolean>

    /** Null where Now Playing shows no heart: a guest, a book or an episode, nothing playing. */
    val heart: StateFlow<Boolean?>

    val downloads: DownloadRepository

    /** Null while no download is loaded on This phone. */
    val downloadPlayer: Flow<Player?>

    val catalog: Catalog

    val artwork: BitmapLoader

    val failures: Flow<CommandFailure>

    /** The media session gives its [external]; without one the player obeys whoever holds it. */
    fun playerFor(target: PlaybackTarget, external: ExternalRequestHandler? = null): Player

    fun speakerName(playerId: String): String

    fun toggleHeart()

    /** The connection stays open while the session's speaker plays; a download needs none and counts as not playing. */
    fun onPlayingChanged(playing: Boolean)

    fun onServiceCreated()

    /** Returns once both targets are This phone; that it cannot be stored does not matter. */
    suspend fun selectPhone()

    suspend fun blocked(): BrowseBlockReason?

    /**
     * With no [query] ("play music"): null while the speaker holds something, which then plays on, else what was played
     * last.
     */
    suspend fun voiceUri(query: String?, focus: String?): String?

    companion object {
        lateinit var instance: PlaybackGraph
    }
}
