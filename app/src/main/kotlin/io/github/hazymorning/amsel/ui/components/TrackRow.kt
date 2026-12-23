package io.github.hazymorning.amsel.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.TrackUi
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.lineHeight
import io.github.hazymorning.amsel.ui.theme.tabular

@Composable
fun TrackRow(
    track: TrackUi,
    lead: RowLead,
    onClick: () -> Unit,
    onMore: () -> Unit,
    playing: Boolean,
    showAlbum: Boolean = false,
    subtitle: String? = listOfNotNull(track.artist, track.album.takeIf { showAlbum }).joinToString(DOT_SEPARATOR),
    twoLines: Boolean = subtitle != null,
    leadWidth: Dp = Sizes.Lead,
) {
    val hasSecond = twoLines && !subtitle.isNullOrBlank()
    ListRow(
        title = track.title,
        subtitle = subtitle,
        lead = lead,
        twoLines = lead == RowLead.Cover || twoLines,
        playing = playing,
        onClick = onClick,
        onLongClick = onMore,
        leadWidth = leadWidth,
        leading = {
            if (lead == RowLead.Cover) {
                Artwork(track.art, Modifier.size(Sizes.RowArt), MediaKind.Track, name = track.album ?: track.title)
            } else {
                TrackNumber(track.number, playing, onTitleLine = hasSecond)
            }
        },
    )
}

@Composable
internal fun TrackNumber(number: Int?, playing: Boolean, onTitleLine: Boolean) {
    val type = MaterialTheme.typography
    val lift = if (onTitleLine) with(LocalDensity.current) { lineHeight(type.bodyMedium) } / 2 else null
    val place = Modifier.fillMaxWidth().then(if (lift != null) Modifier.offset(y = -lift) else Modifier)
    if (playing) {
        Box(place, contentAlignment = Alignment.CenterStart) { PlayBars() }
        return
    }
    LeadNumber(number?.toString().orEmpty(), place)
}

@Composable
fun LeadNumber(text: String, modifier: Modifier) {
    val style = MaterialTheme.typography.bodyMedium.tabular()
    Box(modifier) {
        Text(
            text,
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.trimStartBearing(text, style),
        )
    }
}
