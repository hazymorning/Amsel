package io.github.hazymorning.amsel.data

import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.api.ConnectionState
import io.github.hazymorning.amsel.api.MaClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The socket stays open while the app is in front, This phone is audible or paused by a call, or, until [stale], a
 * speaker plays or This phone holds paused music; it closes 60 s after none of these holds.
 */
internal class SocketController(
    private val client: MaClient,
    private val session: StateFlow<StoredSession?>,
    private val stale: StateFlow<Boolean>,
    private val idleCloseMs: Long,
    private val scope: CoroutineScope,
    private val onStart: (StoredSession) -> Unit,
) {
    enum class Use(val untilStale: Boolean = false) { InFront, Playing(true), Audible, InCall, Holding(true) }

    private val uses = mutableSetOf<Use>()
    private var idleJob: Job? = null

    // Away from home a speaker last reported playing would keep the socket retrying for hours.
    private val active: Boolean get() = uses.any { !it.untilStale || !stale.value }

    init {
        scope.launch { stale.collect { reconcile() } }
    }

    @Synchronized
    fun set(use: Use, on: Boolean) {
        val changed = if (on) uses.add(use) else uses.remove(use)
        if (changed) log.i { "Kept open for ${uses.joinToString().ifEmpty { "nothing" }}" }
        reconcile()
    }

    @Synchronized
    fun reconcile() {
        if (session.value == null) return
        if (active) {
            idleJob?.cancel()
            idleJob = null
            startIfIdle()
        } else if (idleJob == null && client.state.value != ConnectionState.Idle) {
            scheduleIdleClose()
        }
    }

    @Synchronized
    fun wake() {
        if (session.value == null) return
        startIfIdle()
        client.check(always = false)
        if (!active) scheduleIdleClose()
    }

    /** Also a socket closed while [stale], as the phone may be home again. */
    @Synchronized
    fun reconnect() {
        val state = client.state.value
        val closedStale = state == ConnectionState.Idle && stale.value
        if (state != ConnectionState.Offline && state != ConnectionState.Unsupported && !closedStale) return
        start()
        // Not put off once scheduled: a network that keeps coming and going must not postpone the close for ever.
        if (!active && idleJob == null) scheduleIdleClose()
    }

    @Synchronized
    fun tryAgain() {
        if (client.state.value is ConnectionState.Connected) return client.check()
        if (client.state.value != ConnectionState.Idle || uses.isNotEmpty()) reconnect()
    }

    @Synchronized
    fun start() {
        session.value?.let { client.start(it.address, it.token, it.serverId) }
    }

    @Synchronized
    fun stop() = client.stop()

    private fun startIfIdle() {
        val session = session.value ?: return
        if (client.state.value != ConnectionState.Idle) return
        start()
        onStart(session)
    }

    private fun scheduleIdleClose() {
        idleJob?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            delay(idleCloseMs)
            close(coroutineContext[Job])
        }
        idleJob = job
        job.start()
    }

    @Synchronized
    private fun close(job: Job?) {
        if (idleJob != job || active) return
        log.i { "Closed, as nothing needs it" }
        client.stop()
        idleJob = null
    }

    private companion object {
        val log = Logger.withTag("Connection")
    }
}
