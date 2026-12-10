package io.github.hazymorning.amsel.widget

import android.util.SizeF
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Radius
import io.github.hazymorning.amsel.ui.theme.SmoothShape
import io.github.hazymorning.amsel.ui.theme.Space
import kotlin.math.roundToInt

/**
 * Widgets as the home screen shows them, side by side on the wallpaper's colour, smaller where the page is too
 * narrow for them. A null picture keeps its place, so the page does not move when it arrives.
 */
@Composable
internal fun WidgetStage(pictures: List<RemoteViews?>, size: SizeF, wallpaper: Color?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(horizontal = Keyline.Margin)
            .fillMaxWidth()
            .clip(StageShape)
            .background(wallpaper ?: MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = Space.S4, vertical = StageRoom)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.fitted(), horizontalArrangement = Arrangement.spacedBy(Space.S4)) {
            for (picture in pictures) {
                Box(Modifier.requiredSize(size.width.dp, size.height.dp)) {
                    if (picture != null) {
                        AndroidView(
                            factory = { FrameLayout(it) },
                            update = { frame ->
                                frame.removeAllViews()
                                frame.addView(picture.apply(frame.context, frame))
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/** Measured at its own size, then scaled down to the width there is, never up. */
private fun Modifier.fitted() = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints())
    val scale = minOf(1f, constraints.maxWidth.toFloat() / placeable.width.coerceAtLeast(1))
    val width = constraints.constrainWidth((placeable.width * scale).roundToInt())
    val height = constraints.constrainHeight((placeable.height * scale).roundToInt())
    layout(width, height) {
        placeable.placeWithLayer((width - placeable.width) / 2, (height - placeable.height) / 2) {
            scaleX = scale
            scaleY = scale
        }
    }
}

private val StageRoom = 32.dp
private val StageShape = SmoothShape(Radius.Large, Radius.Large, Radius.Large, Radius.Large)
