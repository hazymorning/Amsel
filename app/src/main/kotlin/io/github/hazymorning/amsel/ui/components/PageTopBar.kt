package io.github.hazymorning.amsel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.capHeight
import io.github.hazymorning.amsel.ui.theme.controls
import io.github.hazymorning.amsel.ui.theme.readingColumn

val LocalDockInset = staticCompositionLocalOf<State<Dp>> { mutableStateOf(0.dp) }

@Composable
fun MaterialScreen(
    modifier: Modifier = Modifier,
    bar: (@Composable BoxScope.() -> Unit)?,
    barShown: Boolean? = null,
    narrow: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    val top = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val status = top.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    val barOverlaps = barShown != null
    val shown = animateFloatAsState(if (bar != null && barShown != false) 1f else 0f, Motion.effects(), label = "bar")
    val reserved = if (bar != null && !barOverlaps) Sizes.TopBarHeight else 0.dp
    val dock = LocalDockInset.current
    val padding = remember(status, reserved, dock) { ContentPadding(status + reserved, dock) }
    val edge = remember { ScrollEdgeState() }
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(top.only(WindowInsetsSides.Horizontal))
                .then(if (narrow) Modifier.readingColumn() else Modifier),
        ) {
            CompositionLocalProvider(LocalTopEdge provides edge) { content(padding) }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val room = status + if (barOverlaps) Sizes.TopBarHeight * shown.value else reserved
                    val height = constraints.constrainHeight(room.roundToPx())
                    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                .statusBarBackground(edge),
        )
        if (bar != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(top.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .height(Sizes.TopBarHeight)
                    .graphicsLayer { alpha = if (barOverlaps) shown.value else 1f },
                content = bar,
            )
        }
    }
}

internal val TabTitleCapTop = Space.Sibling

@Composable
fun TabHeader(title: String, modifier: Modifier = Modifier, below: Dp = Space.Sibling) {
    val style = MaterialTheme.typography.displaySmall
    val cap = with(LocalDensity.current) { capHeight(style) }
    Words(
        title,
        style = style,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Keyline.Margin)
            .baselineFrame(top = TabTitleCapTop + cap, bottom = below)
            .capToBaseline(style)
            .trimStartBearing(title, style)
            .semantics { heading() },
    )
}

@Composable
fun PageTopBar(
    title: String?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
    quiet: Boolean = false,
    @DrawableRes backIcon: Int = R.drawable.ic_back,
    backLabel: String = stringResource(R.string.back),
    inset: Dp = 0.dp,
    titleInset: Dp = BarTitleInset,
    shorterTitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val titleAlpha by animateFloatAsState(if (showTitle) 1f else 0f, Motion.effects(), label = "title")
    val colors = MaterialTheme.colorScheme
    val style = if (quiet) quietTitle() else MaterialTheme.typography.titleMedium
    val measurer = rememberTextMeasurer()
    Layout(
        content = {
            Box {
                if (onBack != null) {
                    IconAction(backIcon, backLabel, onBack, edge = GlyphEdge.Start, tint = colors.controls)
                }
            }
            Box {
                if (title != null) {
                    Words(
                        title,
                        style = style,
                        color = if (quiet) colors.onSurfaceVariant else colors.onSurface,
                        textAlign = TextAlign.Center,
                        shorter = listOfNotNull(shorterTitle),
                        modifier = Modifier
                            .graphicsLayer { alpha = titleAlpha }
                            .then(
                                when {
                                    !showTitle -> Modifier.clearAndSetSemantics {}
                                    quiet -> Modifier
                                    else -> Modifier.semantics { heading() }
                                },
                            ),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompositionLocalProvider(LocalContentColor provides colors.controls) { actions() }
            }
        },
        modifier = modifier.fillMaxWidth().height(Sizes.TopBarHeight),
    ) { (back, words, trailing), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val edge = (Keyline.Margin + inset).roundToPx()
        val gap = Space.Sibling.roundToPx()
        val lead = back.measure(loose)
        val acts = trailing.measure(loose)
        val shortest = shorterTitle ?: title.orEmpty()
        val room = barTitleBounds(
            width = width,
            inset = titleInset.roundToPx(),
            taken = Keyline.Margin.roundToPx() + acts.width + gap,
            from = if (lead.width > 0) edge + lead.width + gap else edge,
            needed = measurer.measure(shortest, style, softWrap = false, maxLines = 1).size.width,
        )
        val text = words.measure(loose.copy(maxWidth = room.width))
        layout(width, height) {
            lead.placeRelative(edge, (height - lead.height) / 2)
            text.placeRelative(room.start, (height - text.height) / 2)
            acts.placeRelative(width - edge - acts.width, (height - acts.height) / 2)
        }
    }
}

@Composable
private fun quietTitle() = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal)

internal val BarTitleInset = Keyline.Margin + Sizes.TouchTarget + Space.S2

fun PaddingValues.plus(horizontal: Dp = 0.dp, top: Dp = 0.dp, bottom: Dp = 0.dp): PaddingValues =
    AddedPadding(this, horizontal, top, bottom, baseTop = true)

fun PaddingValues.withTop(top: Dp, bottom: Dp = 0.dp): PaddingValues =
    AddedPadding(this, 0.dp, top, bottom, baseTop = false)

private class AddedPadding(
    private val base: PaddingValues,
    private val horizontal: Dp,
    private val top: Dp,
    private val bottom: Dp,
    private val baseTop: Boolean,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
        base.calculateLeftPadding(layoutDirection) + horizontal

    override fun calculateTopPadding(): Dp = (if (baseTop) base.calculateTopPadding() else 0.dp) + top

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        base.calculateRightPadding(layoutDirection) + horizontal

    override fun calculateBottomPadding(): Dp = base.calculateBottomPadding() + bottom
}

private class ContentPadding(private val top: Dp, private val dock: State<Dp>) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp

    override fun calculateTopPadding(): Dp = top

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp

    override fun calculateBottomPadding(): Dp = dock.value
}
