package io.github.hazymorning.amsel.ui.model

import io.github.hazymorning.amsel.data.ServerExtras
import io.github.hazymorning.amsel.data.downloads.DownloadState

internal fun trackActions(
    track: TrackUi,
    context: ActionsContext = ActionsContext.Library,
    extras: ServerExtras = ServerExtras(),
    dynamicQueue: Boolean = false,
    dj: Boolean = false,
) = ItemActionsUiState.forTrack(track, context, extras, dynamicQueue, dj)

internal fun mediaActions(
    item: MediaUi,
    pinned: Boolean? = null,
    context: ActionsContext = ActionsContext.Library,
    download: DownloadState? = null,
    extras: ServerExtras = ServerExtras(),
    dynamicQueue: Boolean = false,
) = ItemActionsUiState.forMedia(item, pinned, context, download, extras, dynamicQueue)
