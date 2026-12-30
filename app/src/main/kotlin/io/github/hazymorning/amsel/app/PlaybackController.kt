package io.github.hazymorning.amsel.app

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.Player
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.QueueOption
import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.api.isEndlessMix
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.playback.DataPlaybackGraph
import io.github.hazymorning.amsel.playback.PlayRequest
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.playback.failureText
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.positionAt
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface PlaybackEvent {
    class Unreachable(val speaker: SpeakerUi, val again: () -> Unit) : PlaybackEvent

    class Started(val speaker: SpeakerUi) : PlaybackEvent

    class SpokenStarted(val title: String, val speakerId: String) : PlaybackEvent
}

class PlaybackController(
    private val context: Context,
    private val data: DataGraph,
    private val graph: DataPlaybackGraph,
    private val playing: PlaybackState,
    private val messages: MessageController,
    private val scope: CoroutineScope,
) {
    private val _events = Channel<PlaybackEvent>(EVENTS_BUFFER, BufferOverflow.DROP_OLDEST)

    val events: Flow<PlaybackEvent> = _events.receiveAsFlow()

    private var session: SessionConnection? = null
    private val jumps = JumpUndo(messages, context::placeText)
    private val volumes = VolumeSender(scope, data.session.api::setVolume) { id, level, error ->
        playing.optimistic.clear(id)
        messages.show(failureText(error), playing.nameOf(id), retry = { setVolume(id, level) })
    }

    init {
        // Without the speakers, Play on and the dock stay empty until the next connect, so the error
        // shows with Retry each time the app comes to the front meanwhile.
        scope.launch {
            combine(data.sync.speakersFailure, data.session.foreground) { error, inFront -> error?.takeIf { inFront } }
                .filterNotNull()
                .collect { error -> messages.show(failureText(error), retry = data.sync::reloadSpeakers) }
        }
        scope.launch {
            graph.failures.collect { failure ->
                playing.optimistic.clear(failure.playerId)
                messages.show(failure.text, playing.nameOf(failure.playerId), failure.retry)
            }
        }
    }

    suspend fun connect() {
        session = SessionConnection(context)
        session?.controller()
    }

    fun release() {
        session?.release()
        session = null
    }

    private fun reconnect(control: PlayerControl) {
        scope.launch(Dispatchers.Main) {
            release()
            connect()
            control(control)
        }
    }

    /** [startItem] is a track uri to start a list at, or a book's chapter position (`start_item`). */
    fun play(
        uris: List<String>,
        startItem: String? = null,
        shuffle: Boolean = false,
        option: QueueOption = QueueOption.Replace,
        title: String? = null,
        startPositionMs: Long? = null,
    ) {
        val target = graph.target.value
        val speaker = playing.speaker.value
        // In front, a play for a speaker out of reach is held back and This phone offered instead; in the background
        // the server's error says why it fails.
        if (speaker.id == target.playerId && !speaker.isPhone && !speaker.available && data.session.foreground.value) {
            val again = { play(uris, startItem, shuffle, option, title, startPositionMs) }
            _events.trySend(PlaybackEvent.Unreachable(speaker, again))
            return
        }
        val downloaded = uris.singleOrNull()?.takeIf { option == QueueOption.Replace && target.isPhone }
            ?.takeIf { data.downloads.manifest(it) != null }
        if (downloaded != null) return playDownload(downloaded, startPositionMs)
        // Anything else here stops the download's playback; a mix does so only once the server has songs for it.
        val mix = option == QueueOption.Replace && uris.singleOrNull()?.let(::isEndlessMix) == true
        if (target.isPhone && !mix) graph.local.stopDownloadPlayback()
        graph.dispatcher.play(
            PlayRequest(
                target.playerId ?: PlaybackState.PHONE,
                uris,
                option,
                startItem,
                shuffle,
                title,
                target.isPhone,
                startPositionMs,
            ),
        )
        _events.trySend(PlaybackEvent.Started(speaker))
    }

    // The phone's stream, if one plays, is silenced at once and paused, so the two are never heard together.
    private fun playDownload(uri: String, startPositionMs: Long?) {
        val phoneId = graph.phone.playerId.value
        val streams = phoneId != null && data.speakers.players.value[phoneId]?.isPlaying == true
        if (streams && graph.local.now.value == null) {
            graph.phone.hold(true)
            scope.launch { orNullOnFailure { data.session.api.pause(phoneId) } }
        }
        scope.launch(Dispatchers.Main) { graph.local.play(uri, startPositionMs) }
    }

    /**
     * Unless a paused position is set here, played with play_media so the server resumes from its bookmark: the queue's
     * own place can be a stale save restored after This phone left. True when it already plays and nothing was sent.
     */
    fun resume(uri: String, title: String?): Boolean {
        val now = playing.nowPlaying.value
        if (now?.key == uri && now.isPlaying) return true
        if (hasPausedPosition(uri)) control(PlayerControl.PlayPause) else play(listOf(uri), title = title)
        title?.let(::spokenStarted)
        return false
    }

    fun playOrPause(uri: String, title: String?) {
        val plays = playing.uri == uri && playing.nowPlaying.value?.isPlaying == true
        if (plays) control(PlayerControl.PlayPause) else resume(uri, title)
    }

    private fun spokenStarted(title: String) {
        _events.trySend(PlaybackEvent.SpokenStarted(title, playing.speaker.value.id))
    }

    // Sought while paused, or held from before the server rebuilt This phone's queue: play_media would resume from an
    // older bookmark.
    private fun hasPausedPosition(uri: String): Boolean {
        val id = graph.target.value.playerId ?: return false
        return playing.uri == uri && data.downloads.manifest(uri) == null &&
            data.speakers.pausedPosition(id)?.uri == uri
    }

    /**
     * Releases This phone's local hold, which would silence the coming stream, and drops a pause still waiting for an
     * earlier start.
     */
    fun beforePlayOn(queueId: String) {
        if (queueId == graph.phone.playerId.value) graph.phone.hold(false)
        graph.commands.starting(queueId)
    }

    /** The assistant asks, as a car or a headset does: This phone plays, and on its own. */
    fun playFromSearch(query: String, focus: String?) {
        scope.launch {
            // Signed out or on a too-old server, the screen on show already says what to do.
            if (graph.blocked() != null) return@launch
            try {
                graph.selectPhone()
                val phoneId = graph.phone.awaitConnected()
                graph.commands.leaveGroup(phoneId)
                val uri = graph.voiceUri(query.takeIf { it.isNotBlank() }, focus)
                if (uri != null) play(listOf(uri)) else graph.resumePhone(phoneId)
            } catch (e: NoSuchElementException) {
                messages.show(PlaybackR.string.browse_not_found)
            } catch (e: MaException) {
                messages.show(failureText(e, play = true), retry = { playFromSearch(query, focus) })
            }
        }
    }

    /**
     * Play and pause follow what the button shows, taps not yet reported included, so a second tap undoes the first
     * rather than repeating it.
     */
    fun control(control: PlayerControl) {
        val shown = playing.nowPlaying.value
        shown?.jumpBy(control, SystemClock.elapsedRealtime())?.let { jump ->
            jumps.offer(shown.key, jump) { from ->
                if (playing.nowPlaying.value?.key == shown.key) send(PlayerControl.Seek(from))
            }
        }
        send(control)
    }

    private fun send(control: PlayerControl) {
        val id = graph.target.value.playerId
        val shown = playing.nowPlaying.value
        if (control is PlayerControl.SetVolume) {
            id?.let { setVolume(it, control.volume) }
            return
        }
        id?.let { showAtOnce(it, control, shown) }
        scope.launch(Dispatchers.Main) {
            val controller = session?.controller()
            if (controller == null) {
                id?.let(playing.optimistic::clear)
                messages.show(PlaybackR.string.error_not_connected, retry = { reconnect(control) })
                return@launch
            }
            when (control) {
                PlayerControl.PlayPause ->
                    if (shown?.isPlaying ?: controller.playWhenReady) controller.pause() else controller.play()

                PlayerControl.Next -> controller.seekToNext()

                PlayerControl.Previous -> controller.seekToPrevious()

                PlayerControl.SeekBack -> controller.seekBack()

                PlayerControl.SeekForward -> controller.seekForward()

                is PlayerControl.Seek -> controller.seekTo(control.positionMs)

                is PlayerControl.SetShuffle -> controller.shuffleModeEnabled = control.on

                is PlayerControl.SetRepeat -> controller.repeatMode = when (control.mode) {
                    RepeatMode.Off -> Player.REPEAT_MODE_OFF
                    RepeatMode.All -> Player.REPEAT_MODE_ALL
                    RepeatMode.One -> Player.REPEAT_MODE_ONE
                }

                is PlayerControl.SetVolume -> Unit
            }
        }
    }

    private fun setVolume(id: String, level: Int) {
        playing.optimistic.volume(id, level)
        volumes.set(id, level)
    }

    private fun showAtOnce(id: String, control: PlayerControl, shown: NowPlayingUi?) {
        when (control) {
            PlayerControl.PlayPause -> playing.optimistic.playing(id, shown?.isPlaying != true)

            is PlayerControl.SetShuffle -> playing.optimistic.shuffle(id, control.on)

            is PlayerControl.SetRepeat -> playing.optimistic.repeat(id, control.mode)

            // Next within a book seeks to its next chapter, which shows as a seek, not a new item.
            PlayerControl.Next -> {
                val chapter = shown?.let { it.nextChapterStart(it.positionAt(SystemClock.elapsedRealtime())) }
                if (chapter == null) playing.next?.let { playing.optimistic.item(id, it) }
            }

            else -> Unit
        }
    }
}

private const val EVENTS_BUFFER = 8
