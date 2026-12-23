package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.app.PlaylistEdit
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.AppSheet
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.ActionRow
import io.github.hazymorning.amsel.ui.components.Artwork
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetQuestion
import io.github.hazymorning.amsel.ui.components.overhang
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.rowGlyphTop
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.components.sheetScroll
import io.github.hazymorning.amsel.ui.model.ItemAction
import io.github.hazymorning.amsel.ui.model.ItemActionsUiState
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import kotlinx.coroutines.flow.first

@Composable
fun ItemActionsSheetContent(state: ItemActionsUiState, onAction: (ItemAction) -> Unit) {
    val coverTop = rowGlyphTop(RowLead.Cover, twoLines = true)
    val coverBottom = rowGlyphBottom(RowLead.Cover, twoLines = true)
    Column(
        Modifier
            .fillMaxWidth()
            .sheetScroll(end = sheetEnd(RowLead.GlyphUnderCover, twoLines = false), header = false),
    ) {
        ListRow(
            title = state.title,
            subtitle = if (state.djBreak) stringResource(R.string.dj) else state.subtitle,
            modifier = Modifier
                .overhang(top = coverTop, bottom = coverBottom)
                .semantics(mergeDescendants = true) { heading() },
            lead = RowLead.Cover,
            leading = { Artwork(state.art, Modifier.size(Sizes.RowArt), state.kind, name = state.title) },
        )
        Spacer(Modifier.height(Space.BeforeList))
        state.actions.forEach { action ->
            ActionRow(action.icon, stringResource(action.label), { onAction(action) }, lead = RowLead.GlyphUnderCover)
        }
    }
}

@Composable
fun RemoveFromPlaylistQuestion(song: String, playlist: String?, onRemove: () -> Unit, onBack: () -> Unit) {
    SheetQuestion(
        title = stringResource(R.string.player_action_remove_from_playlist),
        question = if (playlist.isNullOrBlank()) {
            stringResource(R.string.player_confirm_remove_from_this_playlist, song)
        } else {
            stringResource(R.string.player_confirm_remove_from_playlist, song, playlist)
        },
        primary = stringResource(R.string.remove),
        onPrimary = onRemove,
        secondary = stringResource(R.string.player_confirm_cancel),
        onSecondary = onBack,
    )
}

@Composable
fun ItemActionsRoute(target: ActionTarget, navigator: Navigator, onClose: (next: AppSheet?) -> Unit) {
    val graph = LocalContext.current.graph
    val app = LocalAppActions.current
    // After a failed removal the page reloads the playlist, so this sheet's position could name another song: it
    // closes.
    LaunchedEffect(target) {
        val playlist = (target as? ActionTarget.Track)?.playlistKey ?: return@LaunchedEffect
        graph.playlists.edits.first { it is PlaylistEdit.Failed && it.playlistKey == playlist }
        onClose(null)
    }
    val transferable by graph.playOn.transferTargets.collectAsStateWithLifecycle()
    val dj = djOffered(target)
    val state = graph.actions.state(target).let { all ->
        val gone = setOfNotNull(
            ItemAction.TransferPlayback.takeIf { transferable.isEmpty() },
            ItemAction.Dj.takeIf { !dj },
        )
        all.copy(actions = all.actions - gone)
    }
    ItemActionsSheetContent(
        state = state,
        onAction = { action ->
            val next = when (action) {
                ItemAction.AddToPlaylist -> AppSheet.Playlists(target.item.key)
                ItemAction.Bookmarks -> AppSheet.Bookmarks(target.item)
                ItemAction.SleepTimer -> AppSheet.SleepTimer
                ItemAction.TransferPlayback -> AppSheet.Transfer
                ItemAction.Dj -> AppSheet.Dj
                ItemAction.RemoveFromPlaylist -> (target as? ActionTarget.Track)?.let(AppSheet::RemoveFromPlaylist)
                ItemAction.PinToHome -> AppSheet.Pin(target.item)
                ItemAction.RemoveDownload -> AppSheet.RemoveDownload(target.item)
                ItemAction.Download -> app.beforeDownload(target.item)
                else -> null
            }
            when {
                next != null -> Unit
                action == ItemAction.AddToFavorites -> app.like(target.item, liked = true)
                action == ItemAction.RemoveFromFavorites -> app.like(target.item, liked = false)
                else -> graph.actions.perform(target, action, navigator)
            }
            onClose(next)
        },
    )
}

@Composable
fun RemoveFromPlaylistRoute(target: ActionTarget.Track, navigator: Navigator, onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    RemoveFromPlaylistQuestion(
        song = target.track.title,
        playlist = target.playlistName,
        onRemove = {
            graph.actions.perform(target, ItemAction.RemoveFromPlaylist, navigator)
            onClose()
        },
        onBack = onClose,
    )
}
