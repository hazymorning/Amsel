package io.github.hazymorning.amsel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.Immutable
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

@Immutable
class DockActions(
    val open: () -> Unit,
    val arrange: () -> Unit,
    val playOn: () -> Unit,
    val volume: () -> Unit,
    val sleepTimer: () -> Unit,
    val toggleFavorite: () -> Unit,
    val control: (PlayerControl) -> Unit,
)

@Composable
fun Dock(
    nowPlaying: NowPlayingUi?,
    speaker: SpeakerUi,
    controls: List<DockControl>,
    actions: DockActions,
    covered: Boolean,
    modifier: Modifier = Modifier,
    tabs: (@Composable RowScope.() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val sides = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    val around = if (isShortWindow()) Space.S4 else Keyline.Margin
    val below = if (tabs == null) footBelow(around) else around
    Column(modifier.fillMaxWidth().pointerInput(Unit) {}) {
        PlayerCard(
            nowPlaying,
            speaker,
            controls,
            actions,
            covered,
            PaddingValues(top = around, bottom = below),
            Modifier.background(colors.surfaceContainerLow).windowInsetsPadding(sides),
        )
        if (tabs != null) {
            NavBar(Modifier.background(colors.surfaceContainerHigh).windowInsetsPadding(sides), content = tabs)
        }
    }
}

@Composable
private fun footBelow(around: Dp): Dp {
    val density = LocalDensity.current
    val inset = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val buttons = WindowInsets.tappableElement.getBottom(density) > 0
    return if (buttons) inset + Space.S3 else maxOf(inset, around)
}
