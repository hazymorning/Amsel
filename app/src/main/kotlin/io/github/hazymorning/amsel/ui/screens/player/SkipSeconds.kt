package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.wholeSeconds
import io.github.hazymorning.amsel.playback.SKIP_BACK_MS
import io.github.hazymorning.amsel.playback.SKIP_FORWARD_MS
import io.github.hazymorning.amsel.playback.skipBackText
import io.github.hazymorning.amsel.playback.skipForwardText
import io.github.hazymorning.amsel.ui.components.capToBaseline
import io.github.hazymorning.amsel.ui.components.trimSideBearings
import io.github.hazymorning.amsel.ui.components.weighted
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.glyphFigures
import io.github.hazymorning.amsel.ui.theme.pressable

@Composable
internal fun SkipSeconds(forward: Boolean, size: Dp, onControl: (PlayerControl) -> Unit) {
    val label = LocalResources.current.run { if (forward) skipForwardText() else skipBackText() }
    val figure = (if (forward) SKIP_FORWARD_MS else SKIP_BACK_MS).wholeSeconds().toString()
    val style = with(LocalDensity.current) { glyphFigures(MaterialTheme.typography.labelMedium, size) }
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .size(Sizes.TouchTarget)
            .pressable(Shapes.Circle, onClickLabel = label) {
                onControl(if (forward) PlayerControl.SeekForward else PlayerControl.SeekBack)
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(weighted(if (forward) R.drawable.ic_skip_forward else R.drawable.ic_skip_back, size)),
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(size),
        )
        Text(
            figure,
            style = style,
            color = ink,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics {}.capToBaseline(style).trimSideBearings(figure, style),
        )
    }
}
