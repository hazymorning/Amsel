package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.DjHost
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.ChoiceSheet
import io.github.hazymorning.amsel.ui.components.label
import io.github.hazymorning.amsel.ui.model.ActionsContext

@Composable
fun DjSheetContent(speaker: String, hosts: List<DjHost>, current: String?, onPick: (hostId: String?) -> Unit) {
    val names = hosts.associate { it.id to it.name }
    ChoiceSheet(
        stringResource(R.string.dj),
        listOf(null) + names.keys,
        current,
        label = { names[it] ?: stringResource(R.string.off) },
        onPick = onPick,
        name = speaker,
    )
}

@Composable
fun DjRoute(onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    val speaker by graph.playing.speaker.collectAsStateWithLifecycle()
    val offered by graph.data.extras.offered.collectAsStateWithLifecycle()
    val talking by graph.djs.hosts.collectAsStateWithLifecycle()
    DjSheetContent(
        speaker = speaker.label(),
        hosts = offered.djHosts,
        current = talking[speaker.id],
        onPick = { host ->
            graph.djs.set(speaker.id, host)
            onClose()
        },
    )
}

// 2.10 sends no event when the hosts or a speaker's DJ change: read again as the sheet opens.
@Composable
internal fun djOffered(target: ActionTarget): Boolean {
    val graph = LocalContext.current.graph
    LaunchedEffect(target) {
        if (target.context == ActionsContext.NowPlaying) graph.djs.refresh()
    }
    val offered by graph.data.extras.offered.collectAsStateWithLifecycle()
    return offered.djHosts.isNotEmpty()
}
