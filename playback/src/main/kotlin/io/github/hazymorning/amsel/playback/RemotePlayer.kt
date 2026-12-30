package io.github.hazymorning.amsel.playback

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import io.github.hazymorning.amsel.api.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withTimeoutOrNull

/** A speaker's volume is its own; This phone's is the phone's media volume. */
@OptIn(UnstableApi::class)
class RemotePlayer(
    private val playerId: String,
    private val snapshots: StateFlow<SpeakerSnapshot?>,
    private val commands: SpeakerCommands,
    private val elapsedRealtime: () -> Long,
    /** This phone; null for a speaker in the home. */
    private val local: LocalOutput?,
    onCommandFailed: (CommandFailure) -> Unit,
    /** A command on its way still goes through when another speaker is picked meanwhile. */
    appScope: CoroutineScope,
    /** Keys and the system slider never raise a speaker past it (0 for none); only the volume sheet does. */
    private val volumeLimit: () -> Int,
    /** The media session's; null for a player only Amsel holds. */
    private val external: ExternalRequestHandler? = null,
) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val commandScope = appScope + Dispatchers.Main.immediate
    private val sender = CommandSender(playerId, snapshots, commands, local, onCommandFailed, commandScope)

    private val asked: ExternalRequestHandler? get() = external?.takeIf { it.asking }

    /** What does not come from Amsel never reaches a speaker in the home; only its volume, which starts nothing. */
    private val refused: Boolean get() = local == null && asked != null

    private val snapshot: SpeakerSnapshot? get() = snapshots.value

    private var queuing: ListenableFuture<*>? = null

    /** A car or voice play waits for play(): a prepare alone starts nothing. */
    private var prepared: PlayRequest? = null

    /** After a media-button resume, shown buffering until the speaker reports what it holds or the play fails. */
    private var standIn: MediaItem? = null

    private var steppingTo: Long? = null

    init {
        scope.launch {
            snapshots.collect {
                if (it?.current != null) standIn = null
                invalidateState()
            }
        }
    }

    override fun getState(): State {
        val state = speakerState(snapshot, phone = local != null, elapsedRealtime)
        return standIn?.let(state::withStandIn) ?: state
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (refused) {
            asked?.run { if (playWhenReady) play() else send(Player::pause) }
            return Futures.immediateVoidFuture()
        }
        val request = prepared.also { prepared = null }
        if (playWhenReady && request != null) {
            // The book or episode already on the speaker carries on: play_media would start it
            // over from the bookmark the server stored at its last pause.
            val current = snapshot?.current
            val carriesOn = current?.spoken == true && request.uris == listOf(current.uri) && request.startItem == null
            if (!carriesOn) return playMedia(request)
            local?.hold(false)
            return playOrPause(true)
        }
        val starting = queuing?.isDone == false || snapshot?.playActionInProgress == true
        if (playWhenReady && starting) {
            // A play() again while play_media starts: play_media already starts playback.
            commands.starting(local?.id ?: playerId)
            return Futures.immediateVoidFuture()
        }
        if (!playWhenReady) standIn = null
        // On this phone a pause is silent at once (before the server round trip); play releases it.
        local?.hold(!playWhenReady)
        return playOrPause(playWhenReady).also(::endStandIn)
    }

    /** Once a resuming play is answered: a speaker that still reports nothing had nothing to resume. */
    private fun endStandIn(sent: ListenableFuture<*>) {
        if (standIn == null) return
        sent.addListener({
            if (snapshot?.current == null && standIn != null) {
                standIn = null
                invalidateState()
            }
        }, MoreExecutors.directExecutor())
    }

    private fun playOrPause(playWhenReady: Boolean): ListenableFuture<*> = if (playWhenReady) {
        send({ it.playing || it.seeking || it.playActionInProgress }) { id -> play(id) }
    } else {
        send({ !it.playing }) { id -> pause(id) }
    }

    override fun handleStop(): ListenableFuture<*> {
        if (refused) return Futures.immediateVoidFuture()
        prepared = null
        local?.hold(true)
        return send({ !it.playing }) { id -> stop(id) }
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val before = snapshot?.current?.queueItemId
        val chapter = chapterTarget(seekCommand)
        if (chapter != null) {
            steppingTo = chapter
            return seek(chapter, step = true, intoSecond = true).also { if (it.isDone) steppingTo = null }
        }
        return when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ->
                send({ it.current?.queueItemId != before }) { id -> next(id) }

            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
                send({ it.current?.queueItemId != before || it.elapsedSeconds < 2 }) { id -> previous(id) }

            Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD -> seek(positionMs, step = true)

            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> {
                // A tapped chapter start rounds up into the chapter, as a step to it does.
                val chapterStart = positionMs in snapshot?.current?.chapterStartsMs.orEmpty()
                seek(positionMs, step = false, intoSecond = chapterStart)
            }

            Player.COMMAND_SEEK_TO_MEDIA_ITEM -> {
                val timeline = currentTimeline
                val target = mediaItemIndex.takeIf { it in 0 until timeline.windowCount }
                    ?.let { timeline.getWindow(it, Timeline.Window()).uid as? String }
                if (target == null || target == before) {
                    Futures.immediateVoidFuture()
                } else {
                    send({ it.current?.queueItemId == target }) { id -> playIndex(id, target) }
                }
            }

            else -> Futures.immediateVoidFuture()
        }
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
        val before = snapshot?.volumeLevel ?: 0
        val asked = deviceVolume.coerceIn(0, MAX_VOLUME)
        val limit = volumeLimit()
        // The system's slider goes no louder than the limit, nor louder than a level above it the
        // volume sheet allowed; it can always go quieter.
        val level = if (limit in 1..<asked && asked > before) maxOf(limit, before) else asked
        return if (level == before) Futures.immediateVoidFuture() else sendVolume(level)
    }

    override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        val before = snapshot?.volumeLevel ?: 0
        val limit = volumeLimit()
        return when {
            limit in 1..before -> Futures.immediateVoidFuture()

            // Within one server step of the limit, the limit is set instead of stepping past it.
            limit > 0 && before + MAX_SERVER_STEP > limit -> sendVolume(limit)

            else -> sendVolume({ (it.volumeLevel ?: 0) > before }) { id -> volumeUp(id) }
        }
    }

    override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        val before = snapshot?.volumeLevel ?: 0
        return sendVolume({ (it.volumeLevel ?: 0) < before }) { id -> volumeDown(id) }
    }

    private fun sendVolume(level: Int) = sendVolume({ it.volumeLevel == level }) { id -> setVolume(id, level) }

    private fun sendVolume(
        confirm: (SpeakerSnapshot) -> Boolean,
        command: suspend SpeakerCommands.(playerId: String) -> Unit,
    ): ListenableFuture<*> = sender.send(external = false, confirm, CONFIRM_VOLUME_MS, command)

    override fun handleSetDeviceMuted(muted: Boolean, flags: Int): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> =
        send({ it.shuffle == shuffleModeEnabled }) { id -> setShuffle(id, shuffleModeEnabled) }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        val mode = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.One
            Player.REPEAT_MODE_ALL -> RepeatMode.All
            else -> RepeatMode.Off
        }
        return send({ it.repeat == mode }) { id -> setRepeat(id, mode) }
    }

    /** Car and voice plays wait for play(): the assistant prepares before its announcement and plays after it. */
    override fun handleSetMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        if (refused) return Futures.immediateVoidFuture()
        val resumed = mediaItems.singleOrNull()?.takeIf { it.mediaId == BrowseIds.RESUME }
        if (resumed != null) {
            prepared = null
            if (snapshot?.current == null) standIn = resumed
            return Futures.immediateVoidFuture()
        }
        prepared = mediaItems.toPlayRequest(playerId, startIndex)
        return Futures.immediateVoidFuture()
    }

    private fun playMedia(request: PlayRequest): ListenableFuture<*> = send({ it.playActionInProgress }) { id ->
        playMedia(request.copy(queueId = id, onPhone = local != null))
    }.also { queuing = it }

    override fun getPlaceholderState(suggestedPlaceholderState: State): State {
        val chapter = steppingTo ?: return suggestedPlaceholderState
        steppingTo = null
        return getState().buildUpon().setContentPositionMs(chapter).build()
    }

    override fun handleRelease(): ListenableFuture<*> {
        scope.cancel()
        return Futures.immediateVoidFuture()
    }

    /** The target shows as soon as it is asked, so a tap right after steps on from it. */
    private fun seek(positionMs: Long, step: Boolean, intoSecond: Boolean = false): ListenableFuture<*> {
        val item = snapshot?.current?.takeUnless { refused } ?: return Futures.immediateVoidFuture()
        val seconds = item.seekSeconds(positionMs, intoSecond)
        sender.seek(external = asked != null, seconds, step)
        val shows = { s: SpeakerSnapshot ->
            s.current?.queueItemId != item.queueItemId || (s.elapsedSeconds == seconds.toDouble() && !s.runs)
        }
        if (snapshot?.let(shows) != false) return Futures.immediateVoidFuture()
        val done = SettableFuture.create<Unit>()
        commandScope.launch {
            withTimeoutOrNull(SHOWN_TIMEOUT_MS) { snapshots.first { it == null || shows(it) } }
            done.set(Unit)
        }
        return done
    }

    /**
     * From a position that includes a seek just asked for; null when the step leaves the item or the command is not a
     * step.
     */
    private fun chapterTarget(command: Int): Long? {
        val starts = snapshot?.current?.chapterStartsMs?.takeIf { it.size >= 2 } ?: return null
        val at = currentPosition
        return when (command) {
            Player.COMMAND_SEEK_TO_NEXT -> ChapterNavigation.nextStart(starts, at)
            Player.COMMAND_SEEK_TO_PREVIOUS -> ChapterNavigation.previousStart(starts, at, MA_RESTART_THRESHOLD_MS)
            else -> null
        }
    }

    private fun send(
        confirm: (SpeakerSnapshot) -> Boolean,
        command: suspend SpeakerCommands.(playerId: String) -> Unit,
    ): ListenableFuture<*> {
        if (refused) return Futures.immediateVoidFuture()
        return sender.send(external = asked != null, confirm, CONFIRM_TIMEOUT_MS, command)
    }

    companion object {
        const val MAX_VOLUME = 100
        const val MA_RESTART_THRESHOLD_MS = 5_000L
        const val CONFIRM_TIMEOUT_MS = 3_000L
        const val CONFIRM_VOLUME_MS = 1_500L

        /** The largest volume_step the server can be set to. See docs/API-NOTES.md, 5.3 "Player commands". */
        const val MAX_SERVER_STEP = 10

        private const val SHOWN_TIMEOUT_MS = 500L
    }
}
