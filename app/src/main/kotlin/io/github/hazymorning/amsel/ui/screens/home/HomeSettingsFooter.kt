package io.github.hazymorning.amsel.ui.screens.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.AlignedGlyph
import io.github.hazymorning.amsel.ui.components.EdgeShadow
import io.github.hazymorning.amsel.ui.components.Words
import io.github.hazymorning.amsel.ui.components.trimSideBearings
import io.github.hazymorning.amsel.ui.components.wordGlyph
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.rememberPress

/** Settings behind Home's end: they stay where they rest while Home's edge rises from them. */
internal fun LazyListScope.settingsFooter(list: LazyListState, onSettings: () -> Unit) {
    item(key = SETTINGS, contentType = SETTINGS) {
        val band = with(LocalDensity.current) { SettingsBand.roundToPx() }
        val room = remember(list, band) { SettingsRoom(list, band) }
        SettingsFooter(onSettings, room.modifier, hidden = { list.layoutInfo.pastEnd(SETTINGS) })
    }
}

/**
 * Room above the band on a Home that fits the screen but not with Settings too: as much as takes the band just past
 * the screen's foot, so it never rests in part. It is read off the list's last layout; a band laid out by an older
 * one is not drawn.
 */
private class SettingsRoom(private val list: LazyListState, private val band: Int) {
    private var laidOut = 0
    private val wanted by derivedStateOf { list.layoutInfo.roomAbove(band) ?: laidOut }

    val modifier = Modifier
        .layout { measurable, constraints ->
            val room = wanted
            laidOut = room
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height + room) { placeable.place(0, room) }
        }
        .drawWithContent { if (wanted == laidOut) drawContent() }
}

/** [hidden]: how much of the band Home still covers, in pixels. */
@Composable
internal fun SettingsFooter(onSettings: () -> Unit, modifier: Modifier = Modifier, hidden: () -> Int = { 0 }) {
    val colors = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    Box(modifier.fillMaxWidth().height(SettingsBand).background(colors.surfaceContainerLow).clipToBounds()) {
        Box(
            Modifier
                .matchParentSize()
                // The whole band lights up; pressed in too, the light would stop short of its edges, so only the
                // words press in.
                .clickable(
                    press,
                    rememberPress(RectangleShape, sink = false),
                    role = Role.Button,
                    onClick = onSettings,
                ),
            contentAlignment = Alignment.Center,
        ) {
            GlyphAndWord(
                R.drawable.ic_settings,
                stringResource(R.string.settings),
                colors.onSurfaceVariant,
                Modifier
                    .graphicsLayer {
                        val covered = hidden().toFloat()
                        translationY = -covered
                        val shown = 1f - covered / SettingsBand.toPx()
                        val words = ((shown - WORDS_FROM) / (1f - WORDS_FROM)).coerceIn(0f, 1f)
                        alpha = words
                        scaleX = WORDS_START_SCALE + (1f - WORDS_START_SCALE) * words
                        scaleY = scaleX
                    }
                    .indication(press, rememberPress(null)),
            )
        }
        // Home's edge casts it, so it stays while the words sink under a press.
        EdgeShadow(Modifier.align(Alignment.TopCenter), below = true)
    }
}

/**
 * [message] over Settings at the foot of [screen], a section's gap between, as at Home's end. Where the two do not
 * fit, they scroll, and Settings wait whole just past the foot rather than rest in part.
 */
@Composable
internal fun MessageOverSettings(screen: Dp, onSettings: () -> Unit, message: @Composable (Modifier) -> Unit) {
    Layout(
        content = {
            message(Modifier.fillMaxWidth())
            SettingsFooter(onSettings)
        },
    ) { (text, settings), constraints ->
        val gap = Space.SectionToHeader.roundToPx()
        val band = SettingsBand.roundToPx()
        val foot = screen.roundToPx()
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val words = text.measure(loose.copy(minHeight = (foot - gap - band).coerceAtLeast(0)))
        val footer = settings.measure(loose)
        val after = words.height + gap
        val top = if (after < foot && after + band > foot) foot else after
        layout(constraints.maxWidth, top + band) {
            words.place(0, 0)
            footer.place(0, top)
        }
    }
}

/** From the top, but on a Home shorter than the screen the last item, Settings, at the foot. */
internal object TopWithLastAtBottom : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        var y = 0
        sizes.forEachIndexed { i, size ->
            outPositions[i] = y
            y += size
        }
        if (sizes.isNotEmpty()) outPositions[sizes.lastIndex] = maxOf(y - sizes.last(), totalSize - sizes.last())
    }
}

// Null while Home's first item is out of sight, Home's height then unknown. The item before Settings is Home's last.
private fun LazyListLayoutInfo.roomAbove(band: Int): Int? {
    val first = visibleItemsInfo.firstOrNull()?.takeIf { it.index == 0 } ?: return null
    val last = visibleItemsInfo.lastOrNull { it.index == totalItemsCount - 2 } ?: return 0
    val home = last.offset + last.size - first.offset
    val screen = viewportEndOffset - afterContentPadding
    return if (home <= screen && home + band > screen) screen - home else 0
}

// viewportEndOffset counts the padding under the dock; offsets start after the padding at the top.
private fun LazyListLayoutInfo.pastEnd(key: Any): Int {
    val item = visibleItemsInfo.lastOrNull()?.takeIf { it.key == key } ?: return 0
    return (item.offset + item.size - (viewportEndOffset - afterContentPadding)).coerceAtLeast(0)
}

// Not clickable: the band around it takes the tap.
@Composable
private fun GlyphAndWord(@DrawableRes icon: Int, text: String, color: Color, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyLarge
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AlignedGlyph(icon, tint = color, size = wordGlyph(style))
        Spacer(Modifier.width(Space.Part))
        Words(text, style = style, color = color, modifier = Modifier.trimSideBearings(text, style))
    }
}

private const val SETTINGS = "settings"

internal val SettingsBand = 112.dp

private const val WORDS_FROM = 0.5f
private const val WORDS_START_SCALE = 0.94f
