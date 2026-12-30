package io.github.hazymorning.amsel.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.MaException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph: PlaybackGraph get() = PlaybackGraph.instance
    private var session: MediaLibrarySession? = null
    private val playingListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                graph.onPlayingChanged(player.speakerPlays)
            }
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            session?.let(::showButtons)
        }
    }

    private var buttonsShown: Pair<Boolean, Boolean?>? = null

    private val held = MutableStateFlow<PlaybackTarget?>(null)

    private var notificationDismissed = false

    override fun onCreate() {
        super.onCreate()
        log.i { "Service starts" }
        graph.onServiceCreated()
        val first = graph.sessionTarget.value
        val built = buildSession(graph.playerFor(first))
        session = built
        current = built
        held.value = first
        built.player.addListener(playingListener)
        showButtons(built)
        scope.launch { graph.heart.collect { showButtons(built) } }
        graph.onPlayingChanged(built.player.speakerPlays)
        // To every controller, so the car, the lock screen or a watch shows it too.
        scope.launch { graph.failures.collect { built.sendError(errorFor(it)) } }
        scope.launch {
            combine(graph.sessionTarget, graph.downloadPlayer) { target, download ->
                target to download?.takeIf { target.isPhone }
            }.collect { (target, download) ->
                val player = built.player
                val stays = when (download) {
                    null -> player is RemotePlayer && target == held.value
                    else -> player === download
                }
                if (stays) return@collect
                swapPlayer(built, download ?: graph.playerFor(target))
                held.value = target
            }
        }
        // This phone playing behind another speaker needs the service in the foreground too.
        scope.launch { graph.phoneAudible.drop(1).collect { triggerNotificationUpdate() } }
    }

    private fun buildSession(player: Player): MediaLibrarySession {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val openApp = launch?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val tree = BrowseTree(
            this,
            graph.catalog,
            scope,
            beforeCarPlay = ::holdPhone,
            blocked = graph::blocked,
            voiceUri = graph::voiceUri,
            openApp,
            onHeart = graph::toggleHeart,
        )
        return MediaLibrarySession.Builder(this, player, tree)
            .setBitmapLoader(graph.artwork)
            .apply { openApp?.let(::setSessionActivity) }
            .build()
    }

    private fun swapPlayer(session: MediaLibrarySession, next: Player) {
        val previous = session.player
        previous.removeListener(playingListener)
        next.addListener(playingListener)
        session.player = next
        if (previous is RemotePlayer) previous.release()
        showButtons(session)
        graph.onPlayingChanged(next.speakerPlays)
    }

    /** COMMAND_SEEK_BACK is offered only for a book or an episode, which gets the skips instead of the heart. */
    private fun showButtons(session: MediaLibrarySession) {
        val spoken = session.player.isCommandAvailable(Player.COMMAND_SEEK_BACK)
        val heart = graph.heart.value.takeUnless { spoken }
        if (buttonsShown == spoken to heart) return
        buttonsShown = spoken to heart
        session.setMediaButtonPreferences(if (spoken) spokenButtons() else listOfNotNull(heart?.let(::heartButton)))
    }

    /** False when This phone could not be selected or the session did not swap to it in time. */
    @VisibleForTesting
    internal suspend fun holdPhone(): Boolean {
        if (graph.target.value.isPhone && held.value?.isPhone == true) return true
        try {
            graph.selectPhone()
        } catch (e: IOException) {
            return false
        }
        return withTimeoutOrNull(SWAP_WAIT_MS) { held.first { it?.isPhone == true } } != null
    }

    private fun errorFor(failure: CommandFailure): SessionError =
        sessionError(failure.error, getString(failure.text, graph.speakerName(failure.playerId)))

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra(MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY, false) == true) {
            notificationDismissed = true
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (session.player.playWhenReady) notificationDismissed = false
        val foreground = startInForegroundRequired || graph.phoneAudible.value
        if (!notificationDismissed) super.onUpdateNotification(session, foreground)
    }

    /**
     * Media3 would pause every player when the task is removed; on a remote speaker that could pause someone else's
     * music, so only the service stops.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val playing = isPlaybackOngoing && session?.player?.playsOrStarts == true
        log.i { "Swiped away, playing: $playing" }
        if (!playing && !graph.phoneAudible.value) stopSelf()
    }

    override fun onDestroy() {
        log.i { "Service stops" }
        scope.cancel()
        session?.run {
            player.removeListener(playingListener)
            if (player is RemotePlayer) player.release()
            release()
        }
        session = null
        current = null
        // Nothing reports the speaker's playing any more: let the socket idle-close as usual.
        graph.onPlayingChanged(false)
        super.onDestroy()
    }

    companion object {
        private const val SWAP_WAIT_MS = 5_000L
        private val log = Logger.withTag("Playback")

        @Volatile
        var current: MediaLibrarySession? = null
            private set
    }
}

/** Buffering counts: a play starting or a seek deep into a long file can take long. */
private val Player.playsOrStarts: Boolean
    get() = playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

/** A download plays from the phone's own files and needs no connection. */
private val Player.speakerPlays: Boolean get() = playsOrStarts && this is RemotePlayer

@OptIn(UnstableApi::class)
internal fun sessionError(error: MaException, message: String): SessionError {
    val code = when {
        error !is MaCommandException -> SessionError.ERROR_IO
        error.isPermissionError -> SessionError.ERROR_PERMISSION_DENIED
        else -> SessionError.ERROR_UNKNOWN
    }
    return SessionError(code, message)
}
