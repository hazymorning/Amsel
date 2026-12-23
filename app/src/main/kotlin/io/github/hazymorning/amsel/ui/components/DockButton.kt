package io.github.hazymorning.amsel.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.navigation.DockControl
import io.github.hazymorning.amsel.ui.screens.player.SkipSeconds

internal val PlayGlyph = 28.dp

internal val PlayDisc = 44.dp

@Composable
internal fun DockButton(control: DockControl, state: NowPlayingUi, actions: DockActions) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    when (control) {
        DockControl.PlayPause -> PlayButton(state.isPlaying, {
            actions.control(PlayerControl.PlayPause)
        }, size = PlayDisc)

        // A book or an episode skips by seconds, as its notification does.
        DockControl.Next -> if (state.spoken) {
            SkipSeconds(forward = true, PlayGlyph, actions.control)
        } else {
            IconAction(
                R.drawable.ic_skip_next,
                stringResource(state.nextLabel),
                { actions.control(PlayerControl.Next) },
                tint = ink,
                enabled = state.canSkip,
            )
        }

        DockControl.Previous -> if (state.spoken) {
            SkipSeconds(forward = false, PlayGlyph, actions.control)
        } else {
            IconAction(
                R.drawable.ic_skip_previous,
                stringResource(state.previousLabel),
                { actions.control(PlayerControl.Previous) },
                tint = ink,
                enabled = state.canSkip,
            )
        }

        DockControl.Favorite -> IconAction(
            if (state.favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
            stringResource(
                if (state.favorite) R.string.player_action_remove_favorite else R.string.player_action_add_favorite,
            ),
            actions.toggleFavorite,
            tint = ink,
            enabled = state.kind == MediaKind.Track && state.key != null && !state.djBreak,
        )

        DockControl.Shuffle -> IconAction(
            control.icon,
            stringResource(control.label),
            { actions.control(PlayerControl.SetShuffle(!state.shuffle)) },
            tint = if (state.shuffle) ink else colors.onSurfaceVariant,
            enabled = state.canShuffle,
        )

        DockControl.Volume -> IconAction(
            control.icon,
            stringResource(control.label),
            actions.volume,
            tint = ink,
            enabled = state.volume != null,
        )

        DockControl.Speaker -> IconAction(
            control.icon,
            stringResource(control.label),
            actions.playOn,
            tint = ink,
        )

        DockControl.Sleep -> IconAction(
            control.icon,
            stringResource(control.label),
            actions.sleepTimer,
            tint = ink,
        )
    }
}
