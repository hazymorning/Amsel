package io.github.hazymorning.amsel.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Without local network access (gated from API 37), a server on the local network fails as unreachable. */
fun Context.needsLocalNetwork(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
    checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED

/** Runs [action] whatever the answer: a server outside the local network works without it. */
@Composable
fun rememberLocalNetworkGate(action: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val current by rememberUpdatedState(action)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { current() }
    return remember(context, ask) {
        {
            if (context.needsLocalNetwork()) ask.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) else current()
        }
    }
}

/** A screen that reloads by itself on reconnecting leaves [load] out. */
@Composable
fun rememberRetry(load: () -> Unit = {}): () -> Unit {
    val session = LocalContext.current.graph.data.session
    return rememberLocalNetworkGate {
        session.reconnect()
        load()
    }
}

@Composable
internal fun OfflineNotice(graph: AppGraph) {
    val context = LocalContext.current
    val reconnect = rememberRetry()
    var asked by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(graph, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val offline = graph.data.session.state.map { it is SessionState.Offline }.distinctUntilChanged()
            try {
                offline.collectLatest {
                    if (!it) {
                        graph.messages.withdraw(reconnect)
                        return@collectLatest
                    }
                    // Android 17 blocks a local server until the user grants local network access: asked once per launch.
                    if (!asked && context.needsLocalNetwork()) {
                        asked = true
                        reconnect()
                    }
                    // A brief drop (a network change, the phone waking) reconnects within the delay and shows nothing.
                    delay(OFFLINE_NOTICE_MS)
                    graph.messages.show(PlaybackR.string.error_not_connected, retry = reconnect)
                }
            } finally {
                graph.messages.withdraw(reconnect)
            }
        }
    }
}

private const val OFFLINE_NOTICE_MS = 8_000L
