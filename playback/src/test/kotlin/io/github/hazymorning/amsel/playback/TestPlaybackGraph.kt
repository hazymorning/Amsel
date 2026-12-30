package io.github.hazymorning.amsel.playback

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.data.downloads.DownloadRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

@OptIn(UnstableApi::class)
private object NoArtwork : BitmapLoader {
    override fun supportsMimeType(mimeType: String) = false

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        Futures.immediateFailedFuture(UnsupportedOperationException())

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        Futures.immediateFailedFuture(UnsupportedOperationException())
}

/** Notes every command with the speaker it is for. */
internal class NotedCommands(private val calls: MutableList<String>) : SpeakerCommands {
    override suspend fun play(playerId: String) = note("play", playerId)

    override suspend fun pause(playerId: String) = note("pause", playerId)

    override suspend fun stop(playerId: String) = note("stop", playerId)

    override suspend fun next(playerId: String) = note("next", playerId)

    override suspend fun previous(playerId: String) = note("previous", playerId)

    override fun seek(playerId: String, positionSeconds: Int, step: Boolean) = note("seek", playerId)

    override suspend fun playIndex(playerId: String, queueItemId: String) = note("play_index", playerId)

    override suspend fun setVolume(playerId: String, level: Int) = note("volume", playerId)

    override suspend fun volumeUp(playerId: String) = note("volume_up", playerId)

    override suspend fun volumeDown(playerId: String) = note("volume_down", playerId)

    override suspend fun setShuffle(playerId: String, enabled: Boolean) = note("shuffle", playerId)

    override suspend fun setRepeat(playerId: String, mode: RepeatMode) = note("repeat", playerId)

    override suspend fun playMedia(request: PlayRequest) = note("play_media ${request.uris.single()}", request.queueId)

    override suspend fun leaveGroup(playerId: String) = note("leave_group", playerId)

    override fun starting(playerId: String) = Unit

    private fun note(command: String, playerId: String) {
        calls += "$command on $playerId"
    }
}

private object ThisPhone : LocalOutput {
    override val id = "phone"

    override fun hold(held: Boolean) = Unit

    override suspend fun awaitConnected() = id
}

internal fun songOn(speaker: String, playing: Boolean) = SpeakerSnapshot(
    name = speaker,
    available = true,
    playing = playing,
    current = QueueEntry("$speaker-song", "library://track/1", "Song", "Artist", "Album", 200, null),
    canSkip = true,
)

internal fun bookOn(speaker: String, playing: Boolean) = SpeakerSnapshot(
    name = speaker,
    available = true,
    playing = playing,
    current = QueueEntry(
        "$speaker-book",
        "library://audiobook/2",
        "Book",
        "Author",
        null,
        270,
        null,
        mediaType = "audiobook",
    ),
    canSeek = true,
    canSkip = true,
)

/** The kitchen plays a song, the study a book; the office and This phone hold a paused song, the bedroom nothing. */
internal object TestPlaybackGraph : PlaybackGraph {
    private val elapsedRealtime: () -> Long = { 1_000L }
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    val phone = MutableStateFlow<SpeakerSnapshot?>(null)
    private val speakers: Map<String, StateFlow<SpeakerSnapshot?>> = mapOf(
        "kitchen" to MutableStateFlow(songOn("kitchen", playing = true)),
        "office" to MutableStateFlow(songOn("office", playing = false)),
        "bedroom" to MutableStateFlow(SpeakerSnapshot("bedroom", available = true, playing = false)),
        "study" to MutableStateFlow(bookOn("study", playing = true)),
        "phone" to phone,
    )

    val targetFlow = MutableStateFlow(PlaybackTarget("kitchen", isPhone = false))
    val playing = mutableListOf<Boolean>()
    val heartFlow = MutableStateFlow<Boolean?>(null)
    val calls = mutableListOf<String>()
    var hearts = 0

    var whileBuilding: (() -> Unit)? = null

    fun reset() {
        targetFlow.value = PlaybackTarget("kitchen", isPhone = false)
        phone.value = songOn("phone", playing = false)
        phoneAudible.value = false
        playing.clear()
        calls.clear()
        whileBuilding = null
        heartFlow.value = null
        hearts = 0
    }

    override val heart: StateFlow<Boolean?> get() = heartFlow

    override fun toggleHeart() {
        hearts++
    }

    override val target: StateFlow<PlaybackTarget> get() = targetFlow
    override val sessionTarget: StateFlow<PlaybackTarget> get() = targetFlow
    override val phoneAudible = MutableStateFlow(false)
    override val downloads: DownloadRepository get() = throw UnsupportedOperationException()
    override val downloadPlayer = flowOf<Player?>(null)
    private val commands: SpeakerCommands = NotedCommands(calls)
    override val catalog: Catalog = Catalogless
    override val artwork: BitmapLoader = NoArtwork
    override val failures: Flow<CommandFailure> = emptyFlow()

    override fun onServiceCreated() = Unit

    override suspend fun blocked(): BrowseBlockReason? = null

    override suspend fun voiceUri(query: String?, focus: String?): String? = null

    override fun speakerName(playerId: String): String = speakers[playerId]?.value?.name ?: playerId

    override fun onPlayingChanged(playing: Boolean) {
        this.playing += playing
    }

    override suspend fun selectPhone() {
        targetFlow.value = PlaybackTarget("phone", isPhone = true)
    }

    override fun playerFor(target: PlaybackTarget, external: ExternalRequestHandler?): Player {
        whileBuilding?.invoke()
        whileBuilding = null
        val id = requireNotNull(target.playerId)
        return RemotePlayer(
            id,
            speakers.getValue(id),
            commands,
            elapsedRealtime,
            local = ThisPhone.takeIf { target.isPhone },
            onCommandFailed = {},
            scope,
            volumeLimit = { 0 },
            external = external,
        )
    }
}
