package io.github.hazymorning.amsel.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.playback.SKIP_BACK_MS
import io.github.hazymorning.amsel.playback.SKIP_FORWARD_MS
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.navigation.DockControl
import io.github.hazymorning.amsel.ui.screens.player.SkipSeconds

/** Size of the seconds-skip glyphs of a book or an episode. */
internal val PlayGlyph = 28.dp

internal val PlayDisc = 44.dp

@Composable
internal fun DockButton(
    control: DockControl,
    state: NowPlayingUi,
    onControl: (PlayerControl) -> Unit,
    onDockControl: (DockControl) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    when (control) {
        // Primary, as on every page: the dock's one focal point, balancing the cover at the start.
        DockControl.PlayPause -> PlayButton(state.isPlaying, { onControl(PlayerControl.PlayPause) }, size = PlayDisc)

        // A book or an episode skips by seconds, as its notification does.
        DockControl.Next -> if (state.spoken) {
            val seconds = (SKIP_FORWARD_MS / 1000).toInt()
            SkipSeconds(
                R.drawable.ic_skip_forward,
                seconds,
                pluralStringResource(PlaybackR.plurals.forward_seconds, seconds, seconds),
                size = PlayGlyph,
            ) {
                onControl(PlayerControl.SeekForward)
            }
        } else {
            IconAction(
                R.drawable.ic_skip_next,
                stringResource(state.nextLabel),
                { onControl(PlayerControl.Next) },
                tint = ink,
                enabled = state.canSkip,
            )
        }

        DockControl.Previous -> if (state.spoken) {
            val seconds = (SKIP_BACK_MS / 1000).toInt()
            SkipSeconds(
                R.drawable.ic_skip_back,
                seconds,
                pluralStringResource(PlaybackR.plurals.back_seconds, seconds, seconds),
                size = PlayGlyph,
            ) {
                onControl(PlayerControl.SeekBack)
            }
        } else {
            IconAction(
                R.drawable.ic_skip_previous,
                stringResource(state.previousLabel),
                { onControl(PlayerControl.Previous) },
                tint = ink,
                enabled = state.canSkip,
            )
        }

        DockControl.Favorite -> IconAction(
            if (state.favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
            stringResource(
                if (state.favorite) R.string.player_action_remove_favorite else R.string.player_action_add_favorite,
            ),
            { onDockControl(DockControl.Favorite) },
            tint = ink,
            enabled = state.kind == MediaKind.Track && state.key != null && !state.djBreak,
        )

        DockControl.Shuffle -> IconAction(
            control.icon,
            stringResource(control.label),
            { onControl(PlayerControl.SetShuffle(!state.shuffle)) },
            tint = if (state.shuffle) ink else colors.onSurfaceVariant,
            enabled = state.canShuffle,
        )

        DockControl.Volume -> IconAction(
            control.icon,
            stringResource(control.label),
            { onDockControl(control) },
            tint = ink,
            enabled = state.volume != null,
        )

        DockControl.Speaker, DockControl.Sleep -> IconAction(
            control.icon,
            stringResource(control.label),
            { onDockControl(control) },
            tint = ink,
        )
    }
}
