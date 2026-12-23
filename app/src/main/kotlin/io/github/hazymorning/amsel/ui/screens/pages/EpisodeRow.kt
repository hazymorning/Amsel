package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.downloads.DownloadState
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.dateText
import io.github.hazymorning.amsel.ui.components.leftText
import io.github.hazymorning.amsel.ui.components.lengthText
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR

@Composable
internal fun EpisodeRow(
    episode: EpisodeUi,
    download: DownloadState?,
    playing: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val media = episode.media
    val parts = listOfNotNull(
        downloadLine(download),
        if (media.fullyPlayed) stringResource(R.string.pages_played) else null,
        episode.date?.let { dateText(it) },
        media.listened?.let { leftText(it.leftSec) } ?: media.durationSec?.let { lengthText(it) },
    )
    ListRow(
        title = media.title,
        subtitle = parts.joinToString(DOT_SEPARATOR).ifEmpty { null },
        twoLines = true,
        playing = playing,
        quiet = media.fullyPlayed && !playing,
        onClick = onClick,
        onLongClick = onMore,
    )
}

@Composable
private fun downloadLine(download: DownloadState?): String? = when (download) {
    null -> null
    DownloadState.Done -> stringResource(R.string.downloaded)
    is DownloadState.Running -> stringResource(R.string.downloading_percent, (download.fraction * PERCENT).toInt())
    is DownloadState.Waiting -> stringResource(R.string.download_waiting)
    is DownloadState.Failed -> stringResource(R.string.download_stopped)
}

private const val PERCENT = 100
