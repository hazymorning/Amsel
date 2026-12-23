package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.Artwork
import io.github.hazymorning.amsel.ui.components.Words
import io.github.hazymorning.amsel.ui.components.capToBaseline
import io.github.hazymorning.amsel.ui.components.leftText
import io.github.hazymorning.amsel.ui.components.lengthText
import io.github.hazymorning.amsel.ui.components.shelfTileWidth
import io.github.hazymorning.amsel.ui.components.trimStartBearing
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.secondLine
import io.github.hazymorning.amsel.ui.model.spoken
import io.github.hazymorning.amsel.ui.theme.Radius
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.SmoothShape
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.capHeight
import io.github.hazymorning.amsel.ui.theme.rememberCoverColors
import io.github.hazymorning.amsel.ui.theme.rememberPress
import io.github.hazymorning.amsel.ui.theme.secondLine
import io.github.hazymorning.amsel.ui.theme.spaced

@Composable
internal fun ListeningSkeleton() {
    val card = rememberCardMetrics(shelfTileWidth())
    SkeletonShelf(Space.Tiles) {
        repeat(SKELETON_CARDS) {
            val fill = MaterialTheme.colorScheme.surfaceContainerLow
            Box(Modifier.size(card.width, card.height).clip(card.shape).background(fill))
        }
    }
}

@Composable
internal fun MediaUi.secondLines(timeLeft: Boolean): List<String> {
    val left = listened?.leftSec?.takeIf { timeLeft } ?: return listOf(secondLine())
    val whole = leftText(left)
    val rounded = leftText(left, wholeHours = true)
    val by = subtitle?.takeIf { it.isNotBlank() }?.plus(DOT_SEPARATOR)
    return listOfNotNull(by?.plus(whole), by?.plus(rounded), whole, rounded).distinct()
}

private class CardMetrics(val width: Dp, val cover: Dp, val words: Dp, val title: Dp, val second: Dp, val height: Dp) {
    val corner = Radius.cover(cover) + Frame

    val shape = SmoothShape(corner)
}

@Composable
private fun rememberCardMetrics(width: Dp): CardMetrics {
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    return remember(width, density, type) {
        with(density) {
            val cover = width - Frame * 2
            val title = Frame + cover + spaced(Space.Caption) + capHeight(type.titleSmall)
            val second = secondLine(type.bodyMedium)
            val foot = spaced(Space.Group) + capHeight(type.bodyMedium) + spaced(Space.S4) + Sizes.ProgressLine
            CardMetrics(width, cover, Frame + Radius.under(Radius.cover(cover)), title, second, title + second + foot)
        }
    }
}

@Composable
internal fun ListeningCard(
    item: MediaUi,
    onClick: () -> Unit,
    onMore: (() -> Unit)?,
    modifier: Modifier,
    resumes: Boolean = false,
) {
    val card = rememberCardMetrics(shelfTileWidth())
    val colors = MaterialTheme.colorScheme
    val presses = remember { MutableInteractionSource() }
    val hue = rememberCoverColors(item.art)
    val paper = remember(hue, colors) { hue?.wash(colors) } ?: colors.surfaceContainerLow
    Box(
        modifier
            .size(card.width, card.height)
            .clip(card.shape)
            .background(paper)
            .combinedClickable(
                interactionSource = presses,
                indication = rememberPress(shape = null),
                role = Role.Button,
                onClickLabel = if (resumes) stringResource(R.string.resume) else null,
                onClick = onClick,
                onLongClickLabel = onMore?.let { stringResource(R.string.more_options_for, item.title) },
                onLongClick = onMore,
            ),
    ) {
        Artwork(
            item.art,
            Modifier.padding(Frame).size(card.cover),
            item.kind,
            interactionSource = presses,
            name = item.title,
        )
        TitleAndAuthor(item, card, Modifier.padding(horizontal = card.words))
        FootText(item, card, Modifier.align(Alignment.BottomStart))
        item.heard?.let { heard ->
            FootLine({ heard }, colors.onSurface, card.corner, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun FootText(item: MediaUi, card: CardMetrics, modifier: Modifier) {
    if (!item.kind.spoken) return
    val left = item.listened?.leftSec
    val text = when {
        left != null -> leftText(left)

        item.fullyPlayed -> stringResource(
            if (item.kind == MediaKind.Audiobook) R.string.pages_finished else R.string.pages_played,
        )

        else -> item.durationSec?.let { lengthText(it) }
    } ?: return
    val type = MaterialTheme.typography
    Words(
        text,
        type.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        shorter = listOfNotNull(left?.let { leftText(it, wholeHours = true) }),
        modifier = modifier
            .padding(
                start = card.words,
                end = card.words,
                bottom = with(LocalDensity.current) { spaced(Space.S4) } + Sizes.ProgressLine,
            )
            .capToBaseline(type.bodyMedium)
            .trimStartBearing(text, type.bodyMedium),
    )
}

// A book or episode without a place may be one whose place a row did not send.
private val MediaUi.heard: Float?
    get() = when {
        !kind.spoken -> null
        fullyPlayed -> 1f
        else -> listened?.share
    }

@Composable
private fun FootLine(fraction: () -> Float, ink: Color, corner: Dp, modifier: Modifier) {
    Canvas(modifier.fillMaxWidth().height(Sizes.ProgressLine)) {
        drawRect(ink.copy(alpha = FOOT_AHEAD))
        val f = fraction().coerceIn(0f, 1f)
        if (f <= 0f) return@Canvas
        val begun = corner.toPx()
        val along = begun + f * (size.width - begun)
        val start = if (layoutDirection == LayoutDirection.Rtl) size.width - along else 0f
        drawRect(ink.copy(alpha = FOOT_HEARD), Offset(start, 0f), Size(along, size.height))
    }
}

@Composable
private fun TitleAndAuthor(item: MediaUi, card: CardMetrics, modifier: Modifier) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val by = item.subtitle?.takeIf { it.isNotBlank() }
    Layout(
        content = {
            Words(
                item.title,
                type.titleSmall,
                color = colors.onSurface,
                maxLines = 2,
                modifier = Modifier.trimStartBearing(item.title, type.titleSmall),
            )
            if (by != null) {
                Words(
                    by,
                    type.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.trimStartBearing(by, type.bodyMedium),
                )
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val title = measurables[0].measure(loose)
        val first = title[FirstBaseline]
        val oneLine = first == title[LastBaseline]
        val author = if (oneLine) measurables.getOrNull(1)?.measure(loose) else null
        val titleAt = card.title.roundToPx() - first
        layout(constraints.maxWidth, constraints.maxHeight) {
            title.placeRelative(0, titleAt)
            author?.placeRelative(0, titleAt + first + card.second.roundToPx() - author[FirstBaseline])
        }
    }
}

private val Frame = Space.S3

private const val SKELETON_CARDS = 2

private const val FOOT_HEARD = 0.32f
private const val FOOT_AHEAD = 0.10f
