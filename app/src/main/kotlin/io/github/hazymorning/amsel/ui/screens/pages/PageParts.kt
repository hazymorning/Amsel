package io.github.hazymorning.amsel.ui.screens.pages

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.Artwork
import io.github.hazymorning.amsel.ui.components.EmptyState
import io.github.hazymorning.amsel.ui.components.MaterialScreen
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.ScrollEdges
import io.github.hazymorning.amsel.ui.components.SkeletonArt
import io.github.hazymorning.amsel.ui.components.plus
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.LocalPageWidth
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.isNight
import io.github.hazymorning.amsel.ui.theme.isSideBySide
import io.github.hazymorning.amsel.ui.theme.pageWidth
import io.github.hazymorning.amsel.ui.theme.rememberCoverColors

internal enum class PageSlot { Art, Title, Actions, Header, Track, Shelf, AlbumRow, Message }

/**
 * [bottom] is the space between the list's last glyph and the dock. The cover heads the list, or in a
 * window on its side stands beside it, as large as the height allows; the bar shows the title once the
 * list has scrolled it away.
 */
@Composable
internal fun PageScaffold(
    title: String?,
    list: LazyListState,
    onBack: () -> Unit,
    kind: MediaKind,
    modifier: Modifier = Modifier,
    bottom: Dp = Space.ListEnd,
    /** The cover; its hue tints the page's head. */
    art: ArtRef? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val beside = isSideBySide()
    // The title follows the cover in the list, or opens it beside the cover.
    val titleIndex = if (beside) 0 else 1
    val titleShown by remember(list, titleIndex) { derivedStateOf { list.firstVisibleItemIndex > titleIndex } }
    val wash = coverWash(art)
    val washHeight = with(LocalDensity.current) { (pageCover() * WASH_COVERS).toPx() }
    MaterialScreen(modifier, bar = { PageTopBar(title, onBack, showTitle = titleShown, actions = actions) }) { insets ->
        if (beside) {
            Row(Modifier.fillMaxSize().drawBehind { drawWash(wash.value, 0f, washHeight) }) {
                Box(
                    Modifier
                        .width(pageWidth() - listWidth())
                        .fillMaxHeight()
                        .padding(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding()),
                    contentAlignment = Alignment.Center,
                ) {
                    val room = Modifier.padding(horizontal = Keyline.Margin, vertical = Space.Sibling)
                    BoxWithConstraints(room) { PageArt(art, kind, title, min(maxWidth, maxHeight)) }
                }
                CompositionLocalProvider(LocalPageWidth provides listWidth()) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        ScrollEdges(list)
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            state = list,
                            contentPadding = insets.plus(bottom = bottom),
                            content = content,
                        )
                    }
                }
            }
        } else {
            ScrollEdges(list)
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        // The tint scrolls away with the head; past it the page is plain.
                        if (list.firstVisibleItemIndex != 0) return@drawBehind
                        drawWash(wash.value, -list.firstVisibleItemScrollOffset.toFloat(), washHeight)
                    },
                state = list,
                contentPadding = insets.plus(bottom = bottom),
            ) {
                // The top padding keeps the cover clear of the fade under the bar.
                item(key = "art", contentType = PageSlot.Art) {
                    Box(Modifier.fillMaxWidth().padding(top = Space.Sibling), contentAlignment = Alignment.Center) {
                        PageArt(art, kind, title, pageCover())
                    }
                }
                content()
            }
        }
    }
}

private fun DrawScope.drawWash(wash: Color, top: Float, height: Float) {
    val brush = Brush.verticalGradient(
        *WashStops.map { (at, share) -> at to wash.copy(alpha = wash.alpha * share) }.toTypedArray(),
        startY = top,
        endY = top + height,
    )
    drawRect(brush, topLeft = Offset(0f, top), size = Size(size.width, height))
}

/** Beside the cover, the list takes this share of the page. */
private const val LIST_SHARE = 0.6f

/** The list's width: the page's, or beside the cover its share of it. */
@Composable
internal fun listWidth(): Dp = if (isSideBySide()) pageWidth() * LIST_SHARE else pageWidth()

// Now Playing's muted hue, shown without a fade; transparent while the cover has none.
@Composable
private fun coverWash(art: ArtRef?): State<Color> {
    val colors = rememberCoverColors(art)
    val scheme = MaterialTheme.colorScheme
    return rememberUpdatedState(remember(colors, scheme) { colors?.wash(scheme) } ?: scheme.surface.copy(alpha = 0f))
}

private const val WASH_COVERS = 2f

private val WashStops = listOf(0f to 1f, 0.35f to 1f, 0.6f to 0.62f, 0.8f to 0.25f, 1f to 0f)

@Composable
internal fun pageCover(): Dp = Sizes.pageCover(pageWidth())

@Composable
private fun PageArt(art: ArtRef?, kind: MediaKind, name: String?, side: Dp) {
    if (name != null) {
        Artwork(art, Modifier.size(side), kind, elevated = !MaterialTheme.colorScheme.isNight, name = name)
    } else {
        SkeletonArt(Modifier.size(side))
    }
}

@Composable
internal fun PageUnavailable(
    @DrawableRes icon: Int,
    message: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MaterialScreen(modifier, bar = { PageTopBar(null, onBack) }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            EmptyState(
                icon,
                message,
                Modifier.fillMaxWidth().weight(1f),
                actionLabel = stringResource(R.string.retry),
                onAction = onRetry,
            )
        }
    }
}
