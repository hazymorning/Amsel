package io.github.hazymorning.amsel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.hazymorning.amsel.ui.navigation.DeepLink
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun OpenDeepLink(
    state: ShellUiState,
    actions: ShellActions,
    tabs: TabStacks,
    layer: PlayerLayerState,
    upNextAsked: MutableState<Boolean>,
) {
    val plays by rememberUpdatedState(state.nowPlaying != null)
    LaunchedEffect(state.opening) {
        val opening = state.opening ?: return@LaunchedEffect
        when (opening) {
            DeepLink.Search -> {
                tabs.openSearch()
                layer.close()
            }

            // Opened cold, the speaker reports shortly after the app shows; if nothing plays within the wait, Home
            // stays rather than Now Playing opening later unasked.
            DeepLink.NowPlaying, DeepLink.UpNext -> withTimeoutOrNull(NOW_PLAYING_WAIT_MS) {
                snapshotFlow { plays }.first { it }
                layer.open()
                if (opening == DeepLink.UpNext) upNextAsked.value = true
            }

            DeepLink.Speakers -> actions.playOn()

            DeepLink.Group -> actions.group()
        }
        actions.opened()
    }
}

val LocalUpNextAsked = staticCompositionLocalOf<MutableState<Boolean>> { mutableStateOf(false) }

@Composable
fun AnswerUpNext(open: suspend () -> Unit) {
    val asked = LocalUpNextAsked.current
    val scope = rememberCoroutineScope()
    val answer by rememberUpdatedState(open)
    LaunchedEffect(asked.value) {
        if (!asked.value) return@LaunchedEffect
        asked.value = false
        scope.launch { answer() }
    }
}

private const val NOW_PLAYING_WAIT_MS = 5_000L
