package io.github.hazymorning.amsel.data

import android.os.SystemClock
import io.github.hazymorning.amsel.api.ConnectionState
import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.MaEvent
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.PlayProgress
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.data.home.HomeRepository
import io.github.hazymorning.amsel.data.library.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** Keeps what the app holds of the server in step with it, and forgets it when the session ends. */
class SyncController(
    private val session: Session,
    private val speakers: SpeakerRepository,
    private val extras: ExtrasRepository,
    library: () -> LibraryRepository,
    private val home: HomeRepository,
    private val scope: CoroutineScope,
    private val forgetServer: suspend () -> Unit,
) {
    private val library by lazy(library)

    @Volatile private var serverWork = serverScope()
    private val homeRefresh = Debounced()
    private val indexRefresh = Debounced()
    private val librarySync = Debounced()
    private val extrasReload = Debounced()
    private val _ended = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits after a session ended and its server's data was cleared; the app clears its own copies then. */
    val ended: SharedFlow<Unit> = _ended.asSharedFlow()

    private val _permissions = MutableStateFlow(EVERYTHING)

    // Everything until the server names the scopes, so no control flickers away and back.
    val permissions: StateFlow<UserPermissions> = _permissions.asStateFlow()

    private val _speakersFailure = MutableStateFlow<MaException?>(null)

    val speakersFailure: StateFlow<MaException?> = _speakersFailure.asStateFlow()

    fun reloadSpeakers() {
        follow { loadSpeakers() }
    }

    /** For the widget: over a socket of its own while the app's is closed. False when the server did not answer. */
    suspend fun refreshSpeakers(): Boolean =
        session.client.state.value is ConnectionState.Connected || session.readOnOwnSocket { speakers.read(it) } != null

    fun start() {
        scope.launch {
            session.state.ends().collect {
                clear()
                _ended.emit(Unit)
            }
        }
        // Events are not replayed after a reconnect, so what they would have changed loads again.
        scope.launch {
            session.state.connects().collect { ready ->
                follow { loadSpeakers() }
                follow { library.syncIfNeeded(ready.server) }
            }
        }
        scope.launch { session.state.connects().collectLatest(::loadForScreens) }
        scope.launch { library.replaced.collect { indexRefresh.restart { showReplacedIndex() } } }
        scope.launch { refreshHomeBetweenVisits() }
        // A book or an episode shows its new place on Home before Home reloads.
        scope.launch { library.progress.collect(home::progress) }
        // Of its own: during a sync the library falls behind, and a pause must not wait for that.
        scope.launch { session.client.events.collect(speakers::onEvent) }
        scope.launch { session.client.events.collect(::onEvent) }
    }

    /** Not on a connection that the car, a headset or the notification opened. */
    private suspend fun loadForScreens(ready: SessionState.Ready) {
        homeRefresh.restart(waitMs = 0) { home.refresh() }
        inFront()
        follow { _permissions.value = UserPermissions.of(ready.user?.role, session.api.scopes()) }
        follow { extras.load() }
    }

    private suspend fun showReplacedIndex() {
        if (library.holdsSpokenWord()) unlessStorageFull { home.offerListening() }
        refreshIndexed()
    }

    // Playlists without a picture get their covers first, so Home shows them with them.
    private suspend fun refreshIndexed() {
        library.coverPlaylists()
        home.refreshIndexed()
    }

    // Random albums change between visits, never while they show.
    private suspend fun refreshHomeBetweenVisits() {
        var leftAt = 0L
        session.foreground.drop(1).collect { front ->
            val ready = session.state.value is SessionState.Ready
            if (!front) {
                leftAt = SystemClock.elapsedRealtime()
                if (ready) follow { home.reshuffle() }
            } else if (ready && SystemClock.elapsedRealtime() - leftAt > AWAY_MS) {
                homeRefresh.restart(waitMs = 0) { home.refresh() }
            }
        }
    }

    private suspend fun onEvent(event: MaEvent) {
        val indexChanged = library.onEvent(event)
        val ready = session.state.value as? SessionState.Ready
        if (event.name == "music_sync_completed" && ready != null) {
            librarySync.restart { library.syncAll(ready.server) }
        }
        if (extras.reloadsOn(event)) extrasReload.restart { extras.load() }
        if (refreshesHome(event, session.user.value?.userId)) homeRefresh.restart { home.refresh() }
        if (indexChanged && event.name in INDEX_CHANGES) indexRefresh.restart { refreshIndexed() }
    }

    private suspend fun loadSpeakers() {
        _speakersFailure.value = failureOf { speakers.refresh() }
    }

    private suspend fun clear() {
        serverWork.coroutineContext.job.cancelAndJoin()
        serverWork = serverScope()
        _permissions.value = EVERYTHING
        _speakersFailure.value = null
        speakers.clear()
        extras.clear()
        home.clear()
        library.clear()
        forgetServer()
    }

    private suspend fun inFront() = session.foreground.first { it }

    private fun follow(load: suspend () -> Unit) = serverWork.launch { orNullOnFailure { load() } }

    private fun serverScope() = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    /** Loads once events have been quiet for a moment and the app is in front. */
    private inner class Debounced {
        private var job: Job? = null

        @Synchronized
        fun restart(waitMs: Long = EVENT_DEBOUNCE_MS, load: suspend () -> Unit) {
            job?.cancel()
            job = follow {
                delay(waitMs)
                inFront()
                load()
            }
        }
    }

    private companion object {
        const val EVENT_DEBOUNCE_MS = 2_000L

        const val AWAY_MS = 30_000L

        val EVERYTHING = UserPermissions(setOf("*"))

        // 2.10 reports a favourite only as media_item_updated. See docs/API-NOTES.md, "Favourites".
        val INDEX_CHANGES = setOf("media_item_updated", "media_item_deleted")
    }
}

private val HOME_EVENTS = setOf(
    "media_item_played",
    "playlog_updated",
    "media_item_added",
    "favorite_updated",
    "music_sync_completed",
)

// Not for a song added or liked, the report every 30 s while anything plays, or another user's progress, which every
// socket receives.
internal fun refreshesHome(event: MaEvent, userId: String?): Boolean {
    if (event.name !in HOME_EVENTS) return false
    if (event.name == "media_item_added" || event.name == "favorite_updated") {
        return event.objectId?.let(ItemUri::parse)?.mediaType != MediaType.Track.api
    }
    if (event.name != "media_item_played" && event.name != "playlog_updated") return true
    val played = event.decode(PlayProgress.serializer()) ?: return true
    return !played.isPlaying && (played.userId == null || played.userId == userId)
}

/** Every Ready: the first connect, each reconnect, and a sign-in after sign-out on the same server. */
internal fun Flow<SessionState>.connects(): Flow<SessionState.Ready> =
    map { it as? SessionState.Ready }.distinctUntilChanged().filterNotNull()

// NeedsSetup straight after Restoring ends nothing: nothing is cleared, the downloads least of all.
internal fun Flow<SessionState>.ends(): Flow<Unit> = flow {
    var before: SessionState = SessionState.Restoring
    collect { now ->
        if (now == SessionState.NeedsSetup && before != SessionState.Restoring && before != now) emit(Unit)
        before = now
    }
}
