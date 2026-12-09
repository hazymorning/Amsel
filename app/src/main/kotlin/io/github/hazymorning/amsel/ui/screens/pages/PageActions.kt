package io.github.hazymorning.amsel.ui.screens.pages

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.IconAction
import io.github.hazymorning.amsel.ui.components.PlayButton
import io.github.hazymorning.amsel.ui.components.RingAction
import io.github.hazymorning.amsel.ui.components.glyphWidth
import io.github.hazymorning.amsel.ui.components.plus
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space

/**
 * Both sides take the same width, so the play button stays centred. [listInk] is how far the list's
 * first glyph sits inside its first item, so that glyph comes [Space.HeaderToList] under the button.
 */
@Composable
internal fun PageActions(
    playing: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    playLabel: String? = null,
    start: PageGlyph? = null,
    end: PageGlyph? = null,
    listInk: Dp = 0.dp,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = Space.Group, bottom = (Space.HeaderToList - listInk).coerceAtLeast(0.dp)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val glyphs = start != null || end != null
        val startGap = glyphGap(start ?: end)
        val endGap = glyphGap(end ?: start)
        val side = Sizes.TouchTarget + max(startGap, endGap)
        if (glyphs) {
            Box(Modifier.width(side).padding(end = startGap), contentAlignment = Alignment.CenterEnd) {
                PageGlyphSlot(start)
            }
        }
        PlayButton(playing, onPlay, size = Sizes.PagePlayButton, label = playLabel)
        if (glyphs) {
            Box(Modifier.width(side).padding(start = endGap), contentAlignment = Alignment.CenterStart) {
                PageGlyphSlot(end)
            }
        }
    }
}

internal class PageGlyph(
    @DrawableRes val icon: Int,
    val label: String,
    val ring: Ring? = null,
    val onClick: () -> Unit,
) {
    /** Download progress: the ring fills with [progress], or spins while it is null. */
    class Ring(val progress: (() -> Float)?)
}

// Shuffle starts playback, so it gives the play button's haptic.
@Composable
internal fun shuffleGlyph(onShuffle: () -> Unit): PageGlyph {
    val haptics = LocalHapticFeedback.current
    return PageGlyph(R.drawable.ic_shuffle, stringResource(R.string.shuffle)) {
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        onShuffle()
    }
}

@Composable
internal fun moreGlyph(title: String, onMore: () -> Unit) =
    PageGlyph(R.drawable.ic_more, stringResource(R.string.more_options_for, title), onClick = onMore)

@Composable
private fun PageGlyphSlot(glyph: PageGlyph?) {
    if (glyph == null) {
        Spacer(Modifier.size(Sizes.TouchTarget))
        return
    }
    val ring = glyph.ring
    if (ring != null) {
        RingAction(glyph.icon, glyph.label, glyph.onClick, ring.progress, tint = MaterialTheme.colorScheme.onSurface)
    } else {
        IconAction(glyph.icon, glyph.label, glyph.onClick, tint = MaterialTheme.colorScheme.onSurface)
    }
}

// The glyph itself, not its touch target, is Space.Group away from the play button.
private fun glyphGap(glyph: PageGlyph?): Dp {
    val ink = glyph?.let { if (it.ring != null) Sizes.Icon else glyphWidth(it.icon) } ?: Sizes.Icon
    return (Space.Group - (Sizes.TouchTarget - ink) / 2).coerceAtLeast(0.dp)
}
