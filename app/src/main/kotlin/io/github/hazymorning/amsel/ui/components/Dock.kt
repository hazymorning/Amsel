package io.github.hazymorning.amsel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.navigation.DockControl
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.isShortWindow

/**
 * [openDrag] is the drag that opens Now Playing, applied to the whole dock while something plays.
 * [covered]: Now Playing lies over the dock, so its song line stops moving. Without [tabs] (the places
 * stand in a rail) the player's row is the dock's foot.
 */
@Composable
fun Dock(
    nowPlaying: NowPlayingUi?,
    speaker: SpeakerUi,
    onOpen: () -> Unit,
    onControl: (PlayerControl) -> Unit,
    onSpeaker: () -> Unit,
    modifier: Modifier = Modifier,
    controls: List<DockControl> = DockControl.Default.visible,
    onDockControl: (DockControl) -> Unit = {},
    onArrange: () -> Unit = {},
    openDrag: Modifier = Modifier,
    covered: Boolean = false,
    tabs: (@Composable RowScope.() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val sides = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    // A phone on its side keeps more of its height for the page.
    val around = if (isShortWindow()) Space.S4 else Keyline.Margin
    Column(
        modifier
            .fillMaxWidth()
            // Hit-testable everywhere, so a touch between its controls never reaches the page below.
            .pointerInput(Unit) {}
            .then(if (nowPlaying != null) openDrag else Modifier),
    ) {
        PlayerCard(
            nowPlaying,
            speaker,
            covered,
            onOpen,
            onControl,
            onSpeaker,
            Modifier.background(colors.surfaceContainerLow).windowInsetsPadding(sides),
            controls = controls,
            onDockControl = onDockControl,
            onArrange = onArrange,
            above = around,
            below = if (tabs == null) footBelow(around) else around,
        )
        if (tabs != null) {
            NavBar(Modifier.background(colors.surfaceContainerHigh).windowInsetsPadding(sides), content = tabs)
        }
    }
}

/** As under the bar's places: the gesture handle within the gap, or 12 over Android's buttons. */
@Composable
private fun footBelow(around: Dp): Dp {
    val density = LocalDensity.current
    val inset = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val buttons = WindowInsets.tappableElement.getBottom(density) > 0
    return if (buttons) inset + Space.S3 else maxOf(inset, around)
}
