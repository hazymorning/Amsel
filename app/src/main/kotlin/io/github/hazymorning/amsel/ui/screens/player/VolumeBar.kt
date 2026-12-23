package io.github.hazymorning.amsel.ui.screens.player

import android.os.SystemClock
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.Words
import io.github.hazymorning.amsel.ui.components.capToBaseline
import io.github.hazymorning.amsel.ui.components.trimStartBearing
import io.github.hazymorning.amsel.ui.theme.DISABLED_ALPHA
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Space
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** [onPast] is told the level a touch asked for above the [limit], where the bar stopped; 0 is no limit. */
@Composable
internal fun VolumeBar(
    name: String,
    level: LevelState,
    enabled: Boolean,
    limit: Int,
    onLevel: (Int) -> Unit,
    onPast: (wanted: Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val touch by rememberUpdatedState(VolumeTouch(level, limit, LocalHapticFeedback.current, onLevel, onPast))
    val state = if (enabled) {
        stringResource(R.string.player_volume_percent, level.shown)
    } else {
        stringResource(R.string.player_volume_fixed)
    }
    val track = colors.surfaceContainerHigh
    val fill = colors.onSurface.copy(alpha = FILL_INK)
    Row(
        Modifier
            .padding(horizontal = Keyline.Margin)
            .fillMaxWidth()
            .height(BarHeight)
            .clip(Shapes.Pill)
            .drawBehind {
                drawRect(track)
                drawRect(fill, size = Size(size.width * level.shown / 100f, size.height))
            }
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(Unit) {
                            detectTapGestures {
                                touch.set((it.x / size.width * 100).roundToInt())
                            }
                        }
                        .pointerInput(Unit) {
                            var at = 0f
                            var ceiling = MAX_LEVEL
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    at = level.shown.toFloat()
                                    ceiling = touch.ceiling()
                                },
                                onDragEnd = { touch.end(at.roundToInt(), ceiling) },
                            ) { change, dx ->
                                change.consume()
                                at = (at + dx / size.width * 100f).coerceIn(0f, 100f)
                                touch.move(at.roundToInt(), ceiling)
                            }
                        }
                } else {
                    Modifier
                },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = name
                stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(level.shown / 100f, 0f..1f)
                if (enabled) {
                    setProgress { target ->
                        touch.set((target * 100).roundToInt())
                        true
                    }
                } else {
                    disabled()
                }
            }
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(horizontal = BarHeight / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.bodyLarge
        Words(
            name,
            style,
            color = colors.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1f).clearAndSetSemantics {}.trimStartBearing(name, style),
        )
        Spacer(Modifier.width(Space.Sibling))
        Percent(level.shown)
    }
}

@Composable
private fun Percent(level: Int) {
    val style = MaterialTheme.typography.bodyMedium
    val widest = stringResource(R.string.player_volume_percent, MAX_LEVEL)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val room = remember(widest, style, density) {
        with(density) { measurer.measure(widest, style, softWrap = false, maxLines = 1).size.width.toDp() }
    }
    Text(
        volumeWords(level),
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.End,
        modifier = Modifier.clearAndSetSemantics {}.widthIn(min = room).capToBaseline(style),
    )
}

private class VolumeTouch(
    private val level: LevelState,
    private val limit: Int,
    private val haptics: HapticFeedback,
    private val onLevel: (Int) -> Unit,
    private val onPast: (Int) -> Unit,
) {
    /** Taken as a touch begins: one that starts above the limit may move freely. */
    fun ceiling() = if (limit > 0 && level.shown <= limit) limit else MAX_LEVEL

    fun move(wanted: Int, ceiling: Int) {
        if (!level.change(minOf(wanted, ceiling))) return
        val atAnEnd = level.shown == 0 || level.shown == ceiling
        haptics.performHapticFeedback(
            if (atAnEnd) HapticFeedbackType.SegmentTick else HapticFeedbackType.SegmentFrequentTick,
        )
        onLevel(level.shown)
    }

    fun end(wanted: Int, ceiling: Int) {
        if (wanted > ceiling) onPast(wanted)
    }

    fun set(target: Int) {
        val wanted = target.coerceIn(0, MAX_LEVEL)
        val ceiling = ceiling()
        move(wanted, ceiling)
        end(wanted, ceiling)
    }
}

private const val MAX_LEVEL = 100

private val BarHeight = 56.dp

private const val FILL_INK = 0.14f

@Composable
internal fun volumeWords(level: Int): String = if (level == 0) {
    stringResource(R.string.player_volume_still)
} else {
    stringResource(R.string.player_volume_percent, level)
}

@Stable
internal class LevelState(initial: Int) {
    var shown by mutableIntStateOf(initial)
        private set
    var touchedAt by mutableLongStateOf(0L)
        private set

    fun change(level: Int): Boolean {
        touchedAt = SystemClock.elapsedRealtime()
        if (level == shown) return false
        shown = level
        return true
    }

    fun settle(reported: Int) {
        shown = reported
    }
}

@Composable
internal fun rememberLevel(reported: Int): LevelState {
    val level = remember { LevelState(reported) }
    LaunchedEffect(reported, level.touchedAt) {
        val wait = level.touchedAt + SETTLE_MS - SystemClock.elapsedRealtime()
        if (wait > 0) delay(wait)
        level.settle(reported)
    }
    return level
}

private const val SETTLE_MS = 1_500L
