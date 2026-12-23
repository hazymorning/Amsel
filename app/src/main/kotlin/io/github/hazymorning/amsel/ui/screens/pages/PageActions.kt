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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.IconAction
import io.github.hazymorning.amsel.ui.components.PlayButton
import io.github.hazymorning.amsel.ui.components.RingAction
import io.github.hazymorning.amsel.ui.components.click
import io.github.hazymorning.amsel.ui.components.glyphWidth
import io.github.hazymorning.amsel.ui.components.plus
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
internal fun PageActions(
    playing: Boolean,
    onPlay: () -> Unit,
    playLabel: String? = null,
    start: PageGlyph? = null,
    end: PageGlyph?,
    listInk: Dp = 0.dp,
) {
    Row(
        Modifier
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
    class Ring(val progress: (() -> Float)?)
}

@Composable
internal fun shuffleGlyph(onShuffle: () -> Unit): PageGlyph {
    val haptics = LocalHapticFeedback.current
    return PageGlyph(R.drawable.ic_shuffle, stringResource(R.string.shuffle)) {
        haptics.click()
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

private fun glyphGap(glyph: PageGlyph?): Dp {
    val ink = glyph?.let { if (it.ring != null) Sizes.Icon else glyphWidth(it.icon) } ?: Sizes.Icon
    return (Space.Group - (Sizes.TouchTarget - ink) / 2).coerceAtLeast(0.dp)
}
