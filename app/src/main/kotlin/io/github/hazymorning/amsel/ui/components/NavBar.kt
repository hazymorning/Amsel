package io.github.hazymorning.amsel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.displayName
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space

private val AroundPlaces = 20.dp

private val UnderPlacesOverButtons = Space.S3

private val TabGlyph = Sizes.Icon

private val Dot = 8.dp

private val DotRing = 2.dp

private val Outward = 2.dp
private const val DIAGONAL = 0.70710677f

private const val ARC_X = 128f
private const val ARC_Y = 88f
private const val HALF_WAY = 64f * 0.70710677f

@Composable
fun NavBar(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    val density = LocalDensity.current
    val buttons = if (WindowInsets.tappableElement.getBottom(density) > 0) {
        WindowInsets.navigationBars.getBottom(density)
    } else {
        0
    }
    val under = MaterialTheme.colorScheme.surfaceContainerLow
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (buttons > 0) {
                    Modifier.drawBehind {
                        drawRect(under, Offset(0f, size.height - buttons), Size(size.width, buttons.toFloat()))
                    }
                } else {
                    Modifier
                },
            )
            .selectableGroup(),
        verticalAlignment = Alignment.Top,
        content = content,
    )
}

@Composable
private fun Modifier.placePadding(rail: Boolean): Modifier {
    if (rail) return fillMaxWidth().padding(vertical = AroundPlaces)
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val buttons = WindowInsets.tappableElement.getBottom(density) > 0
    val inset = with(density) { bars.getBottom(this).toDp() }
    val below = if (buttons) inset + UnderPlacesOverButtons else maxOf(inset, AroundPlaces)
    return padding(top = AroundPlaces, bottom = below)
}

@Composable
fun NavRail(content: @Composable ColumnScope.() -> Unit) {
    val edges = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
    Column(
        Modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .windowInsetsPadding(edges)
            .width(Sizes.Rail)
            .selectableGroup(),
        verticalArrangement = Arrangement.Center,
        content = content,
    )
}

@Composable
fun NavBarItem(
    label: String,
    @DrawableRes icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onArrange: () -> Unit,
    modifier: Modifier,
    rail: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val tint by animateColorAsState(
        if (selected) colors.onSurface else colors.onSurfaceVariant,
        Motion.effects(),
        label = "tab",
    )
    Place(Role.Tab, onClick, onArrange, modifier.semantics { this.selected = selected }, rail) {
        AlignedGlyph(icon, tint = tint, size = TabGlyph, contentDescription = label, trimHeight = true)
    }
}

@Composable
fun NavBarSpeaker(
    speaker: SpeakerUi,
    playing: Boolean,
    onClick: () -> Unit,
    onArrange: () -> Unit,
    rail: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(
        if (playing) R.string.speaker_button_playing else R.string.speaker_button_description,
        speaker.displayName(),
    )
    val dot by animateFloatAsState(if (playing) 1f else 0f, Motion.effects(), label = "speaker dot")
    val moss = colors.tertiary
    val band = colors.surfaceContainerHigh
    Place(Role.Button, onClick, onArrange, modifier.semantics { contentDescription = description }, rail) {
        AlignedGlyph(
            SpeakerButtonGlyph,
            Modifier.drawWithContent {
                drawContent()
                if (dot > 0f) {
                    val outward = if (layoutDirection == LayoutDirection.Ltr) 1 else -1
                    val x = ARC_X + HALF_WAY * outward
                    val on = glyphPoint(SpeakerButtonGlyph, TabGlyph, x, ARC_Y - HALF_WAY, trimHeight = true)
                    val out = Outward.toPx() * DIAGONAL
                    val at = on + Offset(out * outward, -out)
                    drawCircle(band, Dot.toPx() / 2 + DotRing.toPx(), at, alpha = dot)
                    drawCircle(moss, Dot.toPx() / 2, at, alpha = dot)
                }
            },
            tint = colors.onSurfaceVariant,
            size = TabGlyph,
            trimHeight = true,
        )
    }
}

@Composable
private fun Place(
    role: Role,
    onClick: () -> Unit,
    onArrange: () -> Unit,
    modifier: Modifier,
    rail: Boolean,
    glyph: @Composable () -> Unit,
) {
    Box(
        modifier
            .combinedClickable(
                interactionSource = null,
                indication = null,
                role = role,
                onLongClickLabel = stringResource(R.string.bar_arrange),
                onLongClick = onArrange,
                onClick = onClick,
            )
            .placePadding(rail),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.height(TabGlyph), contentAlignment = Alignment.Center) { glyph() }
    }
}
