package io.github.hazymorning.amsel.playback

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.api.Player
import io.github.hazymorning.amsel.api.isGrouped
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.QueueState
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.downloads.DownloadRepository
import io.github.hazymorning.amsel.data.unlessStorageFull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** Everything that plays: the speakers through the server, and This phone. */
@OptIn(UnstableApi::class)
class DataPlaybackGraph(
    context: Context,
    private val data: DataGraph,
    okHttp: OkHttpClient,
    versionName: String,
    private val scope: CoroutineScope,
    override val artwork: BitmapLoader,
    private val heartShown: () -> StateFlow<Boolean?>,
    private val onHeart: () -> Unit,
    private val nameOf: (playerId: String) -> String,
) : PlaybackGraph {
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime
    private val api = data.session.api
    private val wake = data.session::wake

    private val _failures =
        MutableSharedFlow<CommandFailure>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val onFailed: (CommandFailure) -> Unit = { failure ->
        Logger.withTag("Playback").w(failure.error) { if (failure.play) "A play failed" else "A command failed" }
        _failures.tryEmit(failure)
    }
    override val failures: SharedFlow<CommandFailure> = _failures.asSharedFlow()

    val phone = PhoneSpeaker(context, data, okHttp, versionName, scope, onFailed)
    val local = LocalPlayback(context, data.downloads, data.abs, data.network.current, scope, ::playOnPhone)

    private val seekDispatcher = SeekDispatcher(api, wake, data.speakers, phone, scope, elapsedRealtime, onFailed)
    val dispatcher = PlayDispatcher(
        api,
        phone,
        scope,
        data.speakers,
        seekIn = seekDispatcher::seekIn,
        starting = seekDispatcher::starting,
        phoneMixStarts = local::stopDownloadPlayback,
        onFailed,
        elapsedRealtime,
    )
    val commands = MaSpeakerCommands(api, dispatcher, wake, data.speakers, seekDispatcher, scope, data.groups::leave)
    override val catalog = DataCatalog(
        api,
        wake,
        indexed = { it in data.library.heldTypes.first() },
        covers = { uris -> data.library.coversOf(uris).mapValues { (_, covers) -> covers.first() } },
    )
    override val downloads: DownloadRepository get() = data.downloads
    override val downloadPlayer = local.player
    override val phoneAudible = phone.audible
    override val heart: StateFlow<Boolean?> get() = heartShown()

    /** Counts before it is stored: a play from the car waits for no storage, not even a full one. */
    private val phoneTaken = MutableStateFlow(false)
    private val choosing = Mutex()

    /** Away from home This phone, while the speaker chosen at home stays stored. */
    override val target: StateFlow<PlaybackTarget> = combine(
        data.prefs.prefs.filterNotNull().map { it.speakerId },
        phone.playerId,
        phoneTaken,
        data.speakerAccess.away.filterNotNull(),
    ) { selected, phoneId, taken, away ->
        val isPhone = taken || away || selected == null || selected == phoneId
        PlaybackTarget(if (isPhone) phoneId else selected, isPhone)
    }.onEach { phone.setWanted(it.isPhone) }
        .stateIn(scope, SharingStarted.Eagerly, PlaybackTarget(null, isPhone = true))

    override val sessionTarget: StateFlow<PlaybackTarget> =
        combine(target, phone.playerId, data.speakers.players, data.speakers.gone) { selected, phoneId, players, gone ->
            // The app's buttons act through this session: a selected speaker showing anything stays its target.
            val selectedShows =
                selected.playerId?.let(players::get)?.let { it.hasMusic || it.currentMedia != null } == true
            val phoneMusic = phoneId != null && phoneId !in gone && players[phoneId]?.hasMusic == true
            if (selected.isPhone || selectedShows || !phoneMusic) selected else PlaybackTarget(phoneId, isPhone = true)
        }.stateIn(scope, SharingStarted.Eagerly, target.value)

    private val sessionPlaying = MutableStateFlow(false)

    private val _serviceCreated = MutableStateFlow(false)

    val serviceCreated: StateFlow<Boolean> = _serviceCreated.asStateFlow()

    private val snapshotFlows = mutableMapOf<String, StateFlow<SpeakerSnapshot?>>()

    private val staleSince: StateFlow<Long?> =
        data.session.stale.map { stale -> if (stale) elapsedRealtime() else null }
            .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        // A download plays only on this phone: selecting a speaker pauses it.
        target.onEach { if (!it.isPhone) local.pause() }.launchIn(scope + Dispatchers.Main)
        // What the phone plays by itself on the way home plays on there: the speaker chosen before does not take over.
        combine(
            data.speakerAccess.away,
            phone.audible,
            data.speakers.players,
            local.now,
        ) { away, audible, players, download ->
            val byItself = audible && !players.isGrouped(phone.id.orEmpty())
            away == true && (byItself || download?.playing == true)
        }.distinctUntilChanged().filter { it }.onEach { selectPhone() }.launchIn(scope)
        sessionPlaying.onEach(data.session::setPlaying).launchIn(scope)
        // This phone playing behind another speaker keeps the connection open too.
        phone.audible.onEach(data.session::setAudible).launchIn(scope)
        // So does music paused on This phone: the server drops its queue once it leaves (Session.setHolding).
        combine(target, phone.playerId, data.speakers.queues) { selected, id, queues ->
            selected.isPhone && id != null && queues[id]?.queue?.currentItem != null
        }.distinctUntilChanged()
            .onEach(data.session::setHolding)
            .launchIn(scope)
    }

    private fun playOnPhone(request: PlayRequest) {
        scope.launch { commands.playMedia(request.copy(queueId = phone.id.orEmpty(), onPhone = true)) }
    }

    override fun playerFor(target: PlaybackTarget, external: ExternalRequestHandler?): RemotePlayer = RemotePlayer(
        playerId = target.playerId.orEmpty(),
        snapshots = target.playerId?.let(::snapshots) ?: MutableStateFlow(null),
        commands = commands,
        elapsedRealtime = elapsedRealtime,
        local = phone.takeIf { target.isPhone },
        onCommandFailed = onFailed,
        appScope = scope,
        volumeLimit = { data.prefs.prefs.value?.volumeLimit ?: 0 },
        external = external,
    )

    override fun speakerName(playerId: String): String = nameOf(playerId)

    override fun toggleHeart() = onHeart()

    override fun onPlayingChanged(playing: Boolean) {
        sessionPlaying.value = playing
    }

    override fun onServiceCreated() {
        _serviceCreated.value = true
    }

    override suspend fun blocked(): BrowseBlockReason? =
        when (data.session.state.first { it != SessionState.Restoring }) {
            SessionState.NeedsSetup -> BrowseBlockReason.SignIn
            SessionState.Unsupported -> BrowseBlockReason.TooOld
            else -> null
        }

    override suspend fun selectPhone() {
        phoneTaken.value = true
        scope.launch {
            choosing.withLock { if (phoneTaken.value) unlessStorageFull { data.prefs.setSpeaker(null) } }
        }
        target.first { it.isPhone }
        sessionTarget.first { it.isPhone }
    }

    /** What rests on This phone plays on: the download loaded here, else its queue on the server. */
    suspend fun resumePhone(phoneId: String) {
        val download = local.now.value?.manifest?.uri
        if (download != null) return withContext(Dispatchers.Main) { local.play(download) }
        phone.hold(false)
        commands.play(phoneId)
    }

    /** [id] null is This phone. */
    suspend fun select(id: String?, name: String?) = choosing.withLock {
        data.prefs.setSpeaker(id, name)
        phoneTaken.value = false
    }

    override suspend fun voiceUri(query: String?, focus: String?): String? {
        val uri = when {
            query != null -> catalog.search(query, focus)
            holdsSomething() -> return null
            else -> catalog.recent(1).firstOrNull()?.uri
        }
        return uri ?: throw NoSuchElementException("Nothing found for \"${query.orEmpty()}\"")
    }

    private suspend fun holdsSomething(): Boolean {
        wake()
        data.speakers.ensureListed()
        val target = sessionTarget.value
        val id = if (target.isPhone) phone.awaitConnected() else target.playerId
        val player = data.speakers.players.value[id] ?: return false
        return snapshot(player, data.speakers.queues.value[id], starting = false).current != null
    }

    /** While the server is stale a speaker shows paused where it was: nothing says it still plays. */
    @Synchronized
    private fun snapshots(playerId: String): StateFlow<SpeakerSnapshot?> = snapshotFlows.getOrPut(playerId) {
        combine(
            data.speakers.players,
            data.speakers.queues,
            dispatcher.pending,
            staleSince,
        ) { players, queues, pending, since ->
            players[playerId]?.let { player ->
                val now = snapshot(player, queues[playerId], starting = playerId in pending)
                if (since == null) now else now.standingAt(since)
            }
        }.stateIn(scope, SharingStarted.WhileSubscribed(), null)
    }

    fun snapshot(player: Player, queue: QueueState?, starting: Boolean): SpeakerSnapshot = snapshotOf(
        player,
        queue,
        player.currentMedia?.let { data.speakers.position(it, player.isPlaying) },
        starting,
        data.session.images,
        elapsedRealtime(),
    )
}
