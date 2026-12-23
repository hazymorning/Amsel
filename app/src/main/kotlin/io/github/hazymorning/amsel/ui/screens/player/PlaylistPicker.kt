package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.components.Artwork
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.sheetEdges
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun PlaylistPicker(playlists: List<MediaUi>?, onPick: (MediaUi) -> Unit) {
    val end = if (playlists.isNullOrEmpty()) Space.SheetEdge else sheetEnd(RowLead.Cover, twoLines = true)
    Column(Modifier.fillMaxWidth().padding(bottom = end)) {
        SheetHeader(stringResource(R.string.add_to_playlist))
        if (playlists == null) return@Column
        if (playlists.isEmpty()) {
            Spacer(Modifier.height(Space.Group))
            AlignedText(
                stringResource(R.string.no_editable_playlists),
                Modifier.padding(horizontal = Keyline.Margin).widthIn(max = Sizes.Measure),
                MaterialTheme.typography.bodyLarge,
            )
            return@Column
        }
        Spacer(Modifier.height(Space.HeaderToRows))
        val list = rememberLazyListState()
        LazyColumn(Modifier.sheetEdges(list), state = list) {
            items(playlists, key = { it.key }) { playlist ->
                ListRow(
                    title = playlist.title,
                    subtitle = playlist.subtitle,
                    lead = RowLead.Cover,
                    onClick = { onPick(playlist) },
                    leading = {
                        Artwork(playlist.art, Modifier.size(Sizes.RowArt), playlist.kind, name = playlist.title)
                    },
                )
            }
        }
    }
}

@Composable
fun PlaylistsRoute(uri: String, navigator: Navigator, onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    val playlists by produceState<List<MediaUi>?>(null) { value = graph.playlists.editable() }
    PlaylistPicker(
        playlists,
        onPick = { playlist ->
            graph.playlists.add(uri, playlist, open = { navigator.open(Route.Playlist(playlist.key)) })
            onClose()
        },
    )
}
