package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.ConnectionState
import io.github.hazymorning.amsel.api.ImageUrls
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MaAuth
import io.github.hazymorning.amsel.api.MaClient
import io.github.hazymorning.amsel.api.MaUser
import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.api.SignInResult
import io.github.hazymorning.amsel.api.SpeakerAccess
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.data.SocketController.Use
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

class Session(
    prefs: PrefsStore,
    vault: TokenCipher,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    private val deviceName: String,
    network: PhoneNetwork,
    private val speakerAccess: SpeakerAccess,
    idleCloseMs: Long = IDLE_CLOSE_MS,
    staleAfterMs: Long = STALE_AFTER_MS,
) {
    private val store = SessionStore(prefs, vault)
    private val checked = CheckedNetwork(network, prefs, scope)
    val client = MaClient(http, scope, speakerAccess, sameNetwork = checked::isHere)
    val api = MaApi(client)
    val auth = MaAuth(http)

    private val stored = MutableStateFlow<StoredSession?>(null)
    private val restored = MutableStateFlow(false)
    private val changing = Mutex()

    /** True after two minutes of failed connecting; stays true while the socket is closed, until it connects. */
    val stale: StateFlow<Boolean> = scope.staleness(client.state, staleAfterMs)

    @Volatile private var renewal: Job? = null
    private val socket = SocketController(client, stored, stale, idleCloseMs, scope) { session ->
        renewal = scope.launch { store.renew(session.token, api, deviceName) { swapToken(session.token, it) } }
    }

    private val _foreground = MutableStateFlow(false)
    val foreground: StateFlow<Boolean> = _foreground.asStateFlow()

    private val _reading = MutableStateFlow<ConnectionState>(ConnectionState.Idle)

    /** The connection of a [readOnOwnSocket], while it lasts. */
    val reading: StateFlow<ConnectionState> = _reading.asStateFlow()

    private val _upToDate = MutableStateFlow(false)

    /** True while connected, after a deliberate close, and after a [readOnOwnSocket] that got an answer. */
    val upToDate: StateFlow<Boolean> = _upToDate.asStateFlow()

    val address: StateFlow<ServerAddress?> = stored.map { it?.address }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _user = MutableStateFlow<MaUser?>(null)

    /** Kept while offline; cleared on sign-out. */
    val user: StateFlow<MaUser?> = _user.asStateFlow()

    /**
     * Only on the network where the server last passed the `server_id` check does This phone's Sendspin reconnect over
     * plain http by itself.
     */
    val checkedHere: StateFlow<Boolean> get() = checked.here

    val images: ImageUrls? get() = stored.value?.address?.let { ImageUrls(it) }

    val state: StateFlow<SessionState> = combine(restored, stored, client.state) { isRestored, session, conn ->
        when {
            !isRestored -> SessionState.Restoring

            session == null -> SessionState.NeedsSetup

            else -> when (conn) {
                is ConnectionState.Connected -> SessionState.Ready(conn.server, conn.user)
                ConnectionState.Offline -> SessionState.Offline(session.name)
                ConnectionState.SignedOut -> SessionState.NeedsSetup
                ConnectionState.Unsupported -> SessionState.Unsupported
                ConnectionState.Connecting, ConnectionState.Idle -> SessionState.Waiting(session.name)
            }
        }
    }.stateIn(scope, SharingStarted.Eagerly, SessionState.Restoring)

    init {
        scope.launch { client.state.collect(::follow) }
        scope.launch { network.current.drop(1).filterNotNull().collect { tryAgain() } }
        val overPlainHttp = combine(client.state, stored) { state, session ->
            state is ConnectionState.Connected && session?.address?.baseUrl?.isHttps == false
        }
        scope.launch { checked.recheckWhile(overPlainHttp) { reachesHome() } }
    }

    private suspend fun follow(state: ConnectionState) {
        when (state) {
            is ConnectionState.Connected -> {
                _upToDate.value = true
                _user.value = state.user
                val session = stored.value ?: return
                checked.passed()
                if (state.server.name != session.name) {
                    stored.value = session.copy(name = state.server.name)
                    store.saveName(state.server.name)
                }
            }

            ConnectionState.SignedOut -> {
                _upToDate.value = false
                forgetRefused()
            }

            ConnectionState.Offline, ConnectionState.Unsupported -> _upToDate.value = false

            ConnectionState.Idle, ConnectionState.Connecting -> Unit
        }
    }

    // A refused token never works again, so it is not sent again.
    private suspend fun forgetRefused() = changing.withLock {
        // A sign-in that got the lock first has already replaced the refused session.
        if (client.state.value != ConnectionState.SignedOut) return@withLock
        try {
            dropSession()
        } catch (e: IOException) {
            forget()
        }
        socket.stop()
    }

    fun credentials(): Pair<ServerAddress, String>? = stored.value?.let { it.address to it.token }

    suspend fun restore() {
        store.read()?.let {
            stored.value = it
            checked.restore()
        }
        restored.value = true
        socket.reconcile()
    }

    fun setForeground(value: Boolean) {
        _foreground.value = value
        socket.set(Use.InFront, value)
        if (value) tryAgain()
    }

    /** The session's speaker plays or is about to, as the server reports. */
    fun setPlaying(value: Boolean) = socket.set(Use.Playing, value)

    /** This phone's own audio plays or is about to, whichever speaker the session controls. */
    fun setAudible(value: Boolean) = socket.set(Use.Audible, value)

    /**
     * This phone holds paused music: the server drops a departed client's queue and restores it later at an older
     * position.
     */
    fun setHolding(value: Boolean) = socket.set(Use.Holding, value)

    /** Paused by a call: the music resumes after it, so This phone's player must stay on the server. */
    fun setInCall(value: Boolean) = socket.set(Use.InCall, value)

    /**
     * For a caller outside the app (notification, headset, car): the socket closes 60 s after the last call unless
     * something else keeps it.
     */
    fun wake() {
        if (restored.value) return socket.wake()
        scope.launch {
            restored.first { it }
            socket.wake()
        }
    }

    fun reconnect() = socket.reconnect()

    /**
     * On screen-on, in front again or on a new network: reconnects a socket that waits out its backoff, that something
     * would keep, or that no longer answers.
     */
    fun tryAgain() = socket.tryAgain()

    /**
     * None of the app's connect work comes with it. Null when nobody is signed in or the server does not answer in
     * time.
     */
    suspend fun <T : Any> readOnOwnSocket(block: suspend (MaApi) -> T): T? {
        restored.first { it }
        val session = stored.value ?: return null
        val own = MaClient(http, scope, speakerAccess)
        own.start(session.address, session.token, session.serverId)
        val result = try {
            // One attempt: a read for the widget does not wait out the backoff of an absent server.
            val answer = withTimeoutOrNull(GLANCE_WAIT_MS) {
                own.state.first { it != ConnectionState.Idle && it != ConnectionState.Connecting }
            }
            _reading.value = answer ?: ConnectionState.Offline
            if (answer is ConnectionState.Connected) orNullOnFailure { block(MaApi(own)) } else null
        } finally {
            _reading.value = ConnectionState.Idle
            own.stop()
        }
        // If the app's own socket connected meanwhile, its state is newer.
        if (client.state.value !is ConnectionState.Connected) _upToDate.value = result != null
        return result
    }

    /**
     * Whether plain http reaches the household's network from here. Where that is unknown, only the server's first
     * frame is read, which sends no secret.
     */
    suspend fun reachesHome(): Boolean {
        val session = stored.value ?: return false
        if (session.address.baseUrl.isHttps) return false
        return checked.confirm { orNullOnFailure { auth.serverAt(session.address) }?.serverId == session.serverId }
    }

    suspend fun signIn(address: ServerAddress, info: ServerInfo, username: String, password: String): SignInResult =
        auth.signIn(address, info.serverId, username, password, deviceName).also { remember(address, info, it) }

    /** [code] is the Music Assistant session token from the callback URL, not an OAuth code. */
    suspend fun completeHomeAssistant(address: ServerAddress, info: ServerInfo, code: String): SignInResult =
        auth.exchangeToken(address, info.serverId, code, deviceName).also { remember(address, info, it) }

    private suspend fun remember(address: ServerAddress, info: ServerInfo, result: SignInResult) {
        if (result !is SignInResult.Success) return
        val session = StoredSession(address, info.name, result.token, info.serverId)
        changing.withLock {
            checked.forget()
            store.save(session)
            stored.value = session
            socket.stop()
            socket.reconcile()
        }
    }

    /**
     * Drops the session at once, even offline. Throws IOException when the stored token cannot be cleared; the user
     * stays signed in then.
     */
    suspend fun signOut() {
        val wasConnected = client.state.value is ConnectionState.Connected
        dropSession()
        try {
            // Signed out here whatever the answer; the server keeps the token until it expires.
            if (wasConnected) orNullOnFailure { api.logout(3.seconds) }
        } finally {
            socket.stop()
        }
    }

    // Cancels a running token renewal first, so it cannot store a new token after the clear.
    private suspend fun dropSession() {
        renewal?.cancelAndJoin()
        store.clear()
        forget()
        checked.forget()
    }

    private fun forget() {
        stored.value = null
        _user.value = null
    }

    // Revoking a token closes every socket on it, so the new one connects before that.
    private fun swapToken(old: String, fresh: String): Boolean {
        val session = stored.updateAndGet { if (it?.token == old) it.copy(token = fresh) else it }
        if (session?.token != fresh) return false
        socket.start()
        return true
    }

    private companion object {
        const val IDLE_CLOSE_MS = 60_000L

        // Well past a short Wi-Fi drop, which This phone's Sendspin survives.
        const val STALE_AFTER_MS = 120_000L

        // A reachable server answers within a second; an unreachable one is not waited for long.
        const val GLANCE_WAIT_MS = 10_000L
    }
}
