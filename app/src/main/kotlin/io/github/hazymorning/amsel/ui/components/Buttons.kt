package io.github.hazymorning.amsel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.theme.DISABLED_ALPHA
import io.github.hazymorning.amsel.ui.theme.Elevation
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.elevationShadow
import io.github.hazymorning.amsel.ui.theme.firm
import io.github.hazymorning.amsel.ui.theme.lineHeight
import io.github.hazymorning.amsel.ui.theme.pressable
import io.github.hazymorning.amsel.ui.theme.rememberPress

private val ButtonPadding = Space.Group

@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    fill: Color,
    content: Color,
    modifier: Modifier,
    enabled: Boolean,
    custom: (@Composable RowScope.() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val label = if (enabled) content else colors.outline
    Row(
        modifier
            .heightIn(min = Sizes.ButtonHeight)
            .pressable(shape = null, enabled, onClick = onClick)
            .clip(Shapes.Pill)
            .background(if (enabled) fill else colors.surfaceContainerHigh)
            .padding(horizontal = ButtonPadding, vertical = Space.S2),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides label) {
            if (custom != null) {
                custom()
            } else {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge.firm(),
                    color = label,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: (@Composable RowScope.() -> Unit)? = null,
) = PillButton(
    text,
    onClick,
    MaterialTheme.colorScheme.primary,
    MaterialTheme.colorScheme.onPrimary,
    modifier,
    enabled,
    content,
)

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: (@Composable RowScope.() -> Unit)? = null,
) = PillButton(
    text,
    onClick,
    MaterialTheme.colorScheme.surfaceContainerHigh,
    MaterialTheme.colorScheme.onSurface,
    modifier,
    enabled,
    content,
)

@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    @DrawableRes icon: Int? = null,
    color: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String? = null,
    style: TextStyle = MaterialTheme.typography.bodyLarge.firm(),
) {
    val line = with(LocalDensity.current) { lineHeight(style) }
    val reachY = ((Sizes.TouchTarget - line) / 2).coerceAtLeast(0.dp)
    val reachX = Space.S3
    Row(
        Modifier
            .overhang(start = reachX, top = reachY, end = reachX, bottom = reachY)
            .pressable(Shapes.Pill, onClick = onClick)
            .semantics { contentDescription?.let { this.contentDescription = it } }
            .padding(horizontal = reachX, vertical = reachY),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            AlignedGlyph(icon, tint = color, size = wordGlyph(style))
            Spacer(Modifier.width(Space.Part))
        }
        Words(
            text,
            style = style,
            color = color,
            modifier = Modifier.trimSideBearings(text, style),
        )
    }
}

@Composable
fun ToggleIconButton(
    @DrawableRes icon: Int,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    dot: Boolean = false,
    enabled: Boolean = true,
    offTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val colors = MaterialTheme.colorScheme
    val tint by animateColorAsState(if (on) colors.onSurface else offTint, Motion.effects(), label = "toggle")
    val shown by animateFloatAsState(if (on && dot) 1f else 0f, Motion.effects(), label = "dot")
    val below = glyphHeight(icon, Sizes.IconLarge) / 2 + Sizes.ToggleDotGap + Sizes.ToggleDot / 2
    Box(
        modifier
            .size(Sizes.TouchTarget)
            .semantics { contentDescription = label }
            .toggleable(on, null, rememberPress(Shapes.Circle), enabled, Role.Switch, onValueChange = { onClick() })
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .drawWithContent {
                drawContent()
                if (shown > 0f) {
                    drawCircle(
                        colors.onSurface.copy(alpha = shown),
                        Sizes.ToggleDot.toPx() / 2,
                        center.copy(y = center.y + below.toPx()),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AlignedGlyph(icon, tint = tint, size = Sizes.IconLarge)
    }
}

@Composable
fun PlayButton(playing: Boolean, onClick: () -> Unit, size: Dp, label: String? = null) {
    val colors = MaterialTheme.colorScheme
    val glyph = if (size >= Sizes.PlayButton) Sizes.IconLarge else Sizes.Icon
    val icon = if (playing) R.drawable.ic_pause_slim else R.drawable.ic_play
    val description = label ?: stringResource(if (playing) R.string.pause else R.string.play)
    val haptics = LocalHapticFeedback.current
    val target = maxOf(size, Sizes.TouchTarget)
    Box(
        Modifier
            .overhang(
                start = (target - size) / 2,
                top = (target - size) / 2,
                end = (target - size) / 2,
                bottom = (target - size) / 2,
            )
            .size(target)
            .pressable(shape = null, onClickLabel = description) {
                haptics.toggle(!playing)
                onClick()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .elevationShadow(Shapes.Circle, Elevation.Button)
                .clip(Shapes.Circle)
                .background(colors.primary),
            contentAlignment = Alignment.Center,
        ) {
            val shift = if (playing) 0.dp else glyphWidth(icon, glyph) / PLAY_SHIFT
            AlignedGlyph(icon, Modifier.offset(x = shift), tint = colors.onPrimary, size = glyph)
        }
    }
}

private const val PLAY_SHIFT = 8
