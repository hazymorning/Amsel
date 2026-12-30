package io.github.hazymorning.amsel.widget

import android.content.Context
import io.github.hazymorning.amsel.api.ConnectionState
import io.github.hazymorning.amsel.app.PlaybackState
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.playback.DataPlaybackGraph
import io.github.hazymorning.amsel.playback.PlaybackTarget
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class SpeakerFailure(val speakerId: String, val text: String)

interface WidgetSource {
    /** Null while not known yet: before the server answered. */
    val content: Flow<WidgetContent?>

    fun contentOf(speaker: String): Flow<WidgetContent?>

    val failures: Flow<SpeakerFailure>

    val connected: Boolean

    val themeMode: ThemeMode

    /** False where the server cannot be reached. */
    suspend fun refreshSpeakers(): Boolean

    suspend fun lastStarted(): WidgetItem?

    /** A null [speaker] is the one Amsel plays on. */
    fun transport(speaker: String?): WidgetTransport
}

internal class PlaybackWidgetSource(
    private val context: Context,
    private val data: DataGraph,
    private val graph: DataPlaybackGraph,
    private val playing: PlaybackState,
) : WidgetSource {
    private class Server(val session: SessionState, val upToDate: Boolean, val listed: Boolean, val canLike: Boolean)

    private val server = combine(
        data.session.state,
        data.session.upToDate,
        data.speakers.loads,
        data.sync.permissions,
    ) { session, upToDate, loads, permissions ->
        Server(session, upToDate, loads > 0, permissions.canWriteLibrary)
    }

    override val content = combine(playing.speaker, playing.nowPlaying, server) { speaker, np, server ->
        server.content(speaker, playing.nameOf(speaker), np)
    }

    override fun contentOf(speaker: String) =
        combine(playing.allSpeakers, playing.nowPlayingOf(speaker), server) { speakers, np, server ->
            val shown = speakers.firstOrNull { it.id == speaker } ?: SpeakerUi(speaker, "", available = false)
            server.content(shown, playing.nameOf(speaker), np)
        }

    override val failures =
        graph.failures.map { SpeakerFailure(it.playerId, context.getString(it.text, playing.nameOf(it.playerId))) }

    override val connected get() = data.session.client.state.value is ConnectionState.Connected

    override val themeMode get() = ThemeMode.of(data.prefs.prefs.value?.theme)

    override suspend fun refreshSpeakers() = data.sync.refreshSpeakers()

    override suspend fun lastStarted() = graph.catalog.inProgress(1).firstOrNull()?.let { WidgetItem(it.uri, it.title) }

    override fun transport(speaker: String?): WidgetTransport = if (speaker == null) {
        SessionTransport(context, data.session::wake) { on ->
            graph.sessionTarget.value.playerId?.let { playing.optimistic.playing(it, on) }
        }
    } else {
        val target = PlaybackTarget(speaker, isPhone = false)
        SpeakerTransport({ graph.playerFor(target) }, data.session::wake) { on ->
            playing.optimistic.playing(speaker, on)
        }
    }

    private fun Server.content(speaker: SpeakerUi, name: String, np: NowPlayingUi?): WidgetContent? =
        widgetContent(speaker, name, np, session, canLike, upToDate).takeIf { listed || np != null || !it.signedIn }
}
