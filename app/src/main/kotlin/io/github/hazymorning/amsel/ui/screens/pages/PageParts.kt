package io.github.hazymorning.amsel.ui.screens.pages

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import io.github.hazymorning.amsel.ui.components.MoreButton
import io.github.hazymorning.amsel.ui.components.PageTopBar
import io.github.hazymorning.amsel.ui.components.ScrollEdges
import io.github.hazymorning.amsel.ui.components.SkeletonArt
import io.github.hazymorning.amsel.ui.components.plus
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.LocalPageWidth
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.isNight
import io.github.hazymorning.amsel.ui.theme.isSideBySide
import io.github.hazymorning.amsel.ui.theme.pageWidth
import io.github.hazymorning.amsel.ui.theme.rememberCoverColors

internal enum class PageSlot { Track, AlbumRow }

/** [media] is null while it loads. [onMore] puts its menu into the bar, for a page without one beside Play. */
@Composable
internal fun PageScaffold(
    media: MediaUi?,
    onBack: () -> Unit,
    bottom: Dp,
    list: LazyListState = rememberLazyListState(),
    onMore: ((MediaUi) -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val beside = isSideBySide()
    val titleIndex = if (beside) 0 else 1
    val titleShown by remember(list, titleIndex) { derivedStateOf { list.firstVisibleItemIndex > titleIndex } }
    val wash = coverWash(media?.art)
    val washHeight = with(LocalDensity.current) { (pageCover() * WASH_COVERS).toPx() }
    MaterialScreen(
        bar = {
            PageTopBar(media?.title, onBack, showTitle = titleShown) {
                if (media != null && onMore != null) MoreButton(media.title, onClick = { onMore(media) })
            }
        },
    ) { insets ->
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
                    BoxWithConstraints(room) { PageArt(media, min(maxWidth, maxHeight)) }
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
                        if (list.firstVisibleItemIndex != 0) return@drawBehind
                        drawWash(wash.value, -list.firstVisibleItemScrollOffset.toFloat(), washHeight)
                    },
                state = list,
                contentPadding = insets.plus(bottom = bottom),
            ) {
                item(key = "art") {
                    Box(Modifier.fillMaxWidth().padding(top = Space.Sibling), contentAlignment = Alignment.Center) {
                        PageArt(media, pageCover())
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

private const val LIST_SHARE = 0.6f

@Composable
internal fun listWidth(): Dp = if (isSideBySide()) pageWidth() * LIST_SHARE else pageWidth()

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
private fun PageArt(media: MediaUi?, side: Dp) {
    if (media == null) {
        SkeletonArt(Modifier.size(side))
        return
    }
    // There is room for a smart playlist's whole grid.
    val art = media.art?.copy(mosaic = false)
    val elevated = !MaterialTheme.colorScheme.isNight
    Artwork(art, Modifier.size(side), media.kind, elevated = elevated, name = media.title)
}

@Composable
internal fun PageUnavailable(kind: MediaKind, @StringRes message: Int, onBack: () -> Unit, onRetry: () -> Unit) {
    MaterialScreen(bar = { PageTopBar(null, onBack) }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            EmptyState(
                kind.icon,
                stringResource(message),
                Modifier.fillMaxWidth().weight(1f),
                actionLabel = stringResource(R.string.retry),
                onAction = onRetry,
            )
        }
    }
}
