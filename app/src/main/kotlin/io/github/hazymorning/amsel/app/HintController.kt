package io.github.hazymorning.amsel.app

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.annotation.StringRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.endlessMixUri
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.QueueState
import io.github.hazymorning.amsel.data.SECOND_MS
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.glyph
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class HintController(
    private val context: Context,
    private val data: DataGraph,
    private val offers: OfferController,
    private val messages: MessageController,
    private val favorites: FavoritesRepository,
    private val playlists: PlaylistEditor,
    private val playing: PlaybackState,
    private val playOn: PlayOnController,
    private val playback: PlaybackController,
    private val sleepTimer: SleepTimerController,
    private val scope: CoroutineScope,
) {
    private val audio = context.getSystemService(AudioManager::class.java)

    fun start() {
        scope.launch {
            playing.speaker.filterNot { it.isPhone }.map { it.id }.distinctUntilChanged()
                .collect(data.prefs::setHomeSpeaker)
        }
        scope.launch {
            data.session.foreground.filter { it }.collect {
                delay(SETTLE_MS)
                cameBack()
            }
        }
        scope.launch { followQueueEnds() }
        scope.launch { playback.events.collect(::answer) }
        scope.launch { playlists.added.collect(::addedTo) }
        scope.launch { audio.headphonesConnecting().collect { headphonesIn() } }
    }

    private suspend fun answer(event: PlaybackEvent) = when (event) {
        is PlaybackEvent.Unreachable -> unreachable(event.speaker, event.again)
        is PlaybackEvent.Started -> started(event.speaker)
        is PlaybackEvent.SpokenStarted -> spokenStarted(event.title, event.speakerId)
    }

    fun liked(song: MediaUi, choose: () -> Unit) {
        if (song.kind != MediaKind.Track) return
        scope.launch {
            val editable = playlists.editable().ifEmpty { return@launch }
            val lastKey = data.prefs.current().lastPlaylistKey
            val last = editable.firstOrNull { it.key == lastKey }
            offers.offer(
                Offer(
                    title = song.title,
                    art = song.art,
                    line = if (last != null) R.string.hint_liked_into else R.string.hint_liked_playlist,
                    lineArg = last?.title,
                    button = if (last != null) R.string.hint_add else R.string.hint_choose,
                    hint = HintKind.Liked,
                    take = if (last != null) ({ playlists.add(song.key, last) }) else choose,
                ),
            )
        }
    }

    fun unliked(item: MediaUi) {
        messages.showUndo(R.string.hint_unliked, item.title) { favorites.set(item.key, true) }
    }

    private suspend fun addedTo(added: AddedToPlaylist) {
        val playlist = added.playlist
        data.prefs.setLastPlaylist(playlist.key)
        val open = added.open ?: return messages.show(R.string.added_to_playlist, playlist.title)
        offers.offer(
            Offer(
                title = playlist.title,
                art = playlist.art,
                kind = MediaKind.Playlist,
                line = R.string.hint_added,
                button = R.string.hint_open,
                take = open,
            ),
        )
    }

    // No hint kind, so passing it up never turns it off: it stands in for the play that was held back.
    private fun unreachable(speaker: SpeakerUi, again: () -> Unit) {
        offers.offer(
            Offer(
                title = playing.nameOf(speaker),
                glyph = speaker.glyph,
                line = R.string.hint_unreachable,
                button = R.string.hint_play_here,
                take = {
                    scope.launch {
                        playOn.select(playing.phone)
                        withTimeoutOrNull(SELECT_WAIT_MS) { playing.speaker.first { it.isPhone } } ?: return@launch
                        again()
                    }
                },
            ),
        )
    }

    private fun started(speaker: SpeakerUi) {
        val volume = if (speaker.isPhone) audio.getStreamVolume(AudioManager.STREAM_MUSIC) else speaker.volume
        if (volume != 0) return
        offers.offer(
            Offer(
                title = playing.nameOf(speaker),
                glyph = speaker.glyph,
                line = R.string.hint_silent,
                button = R.string.louder,
                hint = HintKind.Silent,
                take = { if (speaker.isPhone) raisePhone() else playback.control(PlayerControl.SetVolume(LOUDER)) },
            ),
        )
    }

    private fun raisePhone() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max * LOUDER / 100, AudioManager.FLAG_SHOW_UI)
    }

    private suspend fun spokenStarted(title: String, speakerId: String) {
        if (!atNight(LocalTime.now().hour)) return
        val prefs = data.prefs.current()
        val now = System.currentTimeMillis()
        val offeredTonight = prefs.sleepOfferedAt?.let { now - it < NIGHT_MS } == true
        if (offeredTonight || prefs.sleepOnPlay || sleepTimer.timers.value[speakerId] != null) return
        data.prefs.setSleepOffered(now)
        offers.offer(
            Offer(
                title = title,
                glyph = R.drawable.ic_sleep,
                line = R.string.hint_sleep,
                button = R.string.hint_sleep_minutes,
                buttonArg = prefs.sleepMinutes,
                hint = HintKind.Sleep,
                take = { sleepTimer.set(speakerId, SleepMode.Minutes(prefs.sleepMinutes)) },
            ),
        )
    }

    private suspend fun cameBack() {
        val now = playingNow() ?: return
        val speaker = playing.speaker.value
        val wifiSince = data.network.wifiSince
        when {
            wifiSince == null && !speaker.isPhone && data.prefs.current().speakersFromAway ->
                offerMove(now, playing.phone, HintKind.Away, R.string.hint_away, playing.nameOf(speaker))

            wifiSince != null && speaker.isPhone && SystemClock.elapsedRealtime() - wifiSince < ARRIVED_MS -> {
                if (!data.speakerAccess.allowsSpeakers()) return
                val homeId = data.prefs.current().homeSpeakerId
                val home = playing.allSpeakers.value.firstOrNull { it.id == homeId } ?: return
                if (!home.available || home.isPlaying) return
                offerMove(now, home, HintKind.Home, R.string.hint_home, playing.nameOf(home), R.string.resume)
            }
        }
    }

    private fun headphonesIn() {
        val now = playingNow() ?: return
        if (!playing.speaker.value.isPhone) {
            offerMove(now, playing.phone, HintKind.Headphones, R.string.hint_headphones)
        }
    }

    private fun playingNow(): NowPlayingUi? = playing.nowPlaying.value?.takeIf { it.isPlaying }

    private fun offerMove(
        now: NowPlayingUi,
        to: SpeakerUi,
        hint: HintKind,
        @StringRes line: Int,
        lineArg: String? = null,
        @StringRes button: Int = R.string.hint_play_here,
    ) {
        val from = playing.speaker.value
        offers.offer(
            Offer(
                title = now.title,
                art = now.art,
                kind = now.kind,
                line = line,
                lineArg = lineArg,
                button = button,
                hint = hint,
                take = { playOn.moveTo(to, from) },
            ),
        )
    }

    private suspend fun followQueueEnds() {
        var before: Pair<String, QueueState?>? = null
        combine(playing.speaker, data.speakers.queues) { speaker, queues -> speaker.id to queues[speaker.id] }
            .collect { now ->
                // Compares the same speaker's queue only: picking another speaker is not an ending.
                val last = before?.takeIf { it.first == now.first }?.second
                before = now
                val state = now.second ?: return@collect
                if (last != null && queueEnded(last, state, SystemClock.elapsedRealtime())) ended(last)
            }
    }

    private fun ended(last: QueueState) {
        val song = last.queue.currentItem?.mediaItem ?: return
        if (song.mediaType != "track" || !data.extras.offered.value.mix) return
        offers.offer(
            Offer(
                title = song.name,
                art = playing.nowPlaying.value?.art,
                line = R.string.hint_ended,
                button = R.string.hint_go_on,
                hint = HintKind.Ended,
                take = {
                    val title = context.getString(R.string.endless_mix_of, song.name)
                    playback.play(listOf(endlessMixUri(song.uri)), title = title)
                },
            ),
        )
    }

    private companion object {
        // Percent of the speaker's or the phone's range: audible without startling.
        const val LOUDER = 30

        const val NIGHT_MS = 8 * 60 * 60 * SECOND_MS

        const val SETTLE_MS = 1_500L

        const val SELECT_WAIT_MS = 2_000L

        // The user just got home; later the phone is where they want the music.
        const val ARRIVED_MS = 30 * 60 * SECOND_MS
    }
}

// No ending: a queue left empty (its music moved away) or a dynamic one, which the server keeps filling.
internal fun queueEnded(before: QueueState, now: QueueState, nowMs: Long): Boolean {
    val queue = now.queue
    if (!before.queue.isPlaying || queue.state != IDLE || queue.isDynamic) return false
    if (queue.nextItem != null || queue.items == 0) return false
    val length = before.queue.currentItem?.duration ?: return false
    return before.secondsAt(nowMs) >= length - END_SLACK_S
}

internal fun atNight(hour: Int): Boolean = hour >= EVENING || hour < MORNING

private const val IDLE = "idle"

private const val END_SLACK_S = 10

private const val EVENING = 21
private const val MORNING = 5
