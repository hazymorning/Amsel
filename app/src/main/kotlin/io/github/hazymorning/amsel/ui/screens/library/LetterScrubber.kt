package io.github.hazymorning.amsel.ui.screens.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.centreOnGlyphs
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import java.text.Normalizer
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val LINGER_MS = 1500L

private val ThumbWidth = Space.S1
private val ThumbLength = Space.S10

private val ThumbInset = (Keyline.Margin - ThumbWidth) / 2

private val Bubble = Space.S16

private val BubbleEndInset = Keyline.Margin + Sizes.TouchTarget - Bubble / 2

private val Lane = Keyline.Margin + Space.S3

@Composable
internal fun LetterScrubber(letters: List<LetterJump>, scroll: KindScrollState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val current by remember(letters, scroll) {
        derivedStateOf { letters.indexOfLast { it.index <= scroll.index - HEADER_ITEMS }.coerceAtLeast(0) }
    }
    var held by remember { mutableStateOf<Int?>(null) }
    var heldFraction by remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf(false) }
    val moving = scroll.state.isScrollInProgress || held != null
    LaunchedEffect(moving) {
        if (!moving) delay(LINGER_MS)
        shown = moving
    }

    fun jumpTo(letter: Int) {
        scope.launch { scroll.scrollTo(letters[letter].index + HEADER_ITEMS) }
    }

    BoxWithConstraints(modifier.width(Lane).fillMaxHeight()) {
        val density = LocalDensity.current
        val travel = with(density) { (maxHeight - ThumbLength).toPx() }.coerceAtLeast(1f)
        val thumbHalf = with(density) { ThumbLength.toPx() / 2 }
        fun fraction() = if (held != null) heldFraction else scroll.progress.coerceIn(0f, 1f)
        fun thumbY() = (fraction() * travel).roundToInt()

        LetterSteps(letters, current, ::jumpTo, Modifier.matchParentSize())
        val alpha by animateFloatAsState(if (shown) 1f else 0f, Motion.effects(), label = "thumb")
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(-ThumbInset.roundToPx(), thumbY()) }
                .graphicsLayer { this.alpha = alpha }
                .size(ThumbWidth, ThumbLength)
                .background(MaterialTheme.colorScheme.onSurfaceVariant, Shapes.Pill),
        )
        if (shown) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, thumbY() - ((Sizes.TouchTarget - ThumbLength) / 2).roundToPx()) }
                    .wrapContentWidth(Alignment.End, unbounded = true)
                    .size(Sizes.TouchTarget)
                    .pointerInput(letters, scroll, travel) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            scope.launch { scroll.state.stopScroll() }
                            heldFraction = fraction()
                            held = current
                            try {
                                var y = heldFraction * travel
                                drag(down.id) { change ->
                                    y += change.positionChange().y
                                    change.consume()
                                    heldFraction = (y / travel).coerceIn(0f, 1f)
                                    val letter = (heldFraction * letters.size).toInt().coerceIn(0, letters.lastIndex)
                                    if (letter != held) jumpTo(letter)
                                    held = letter
                                }
                            } finally {
                                held = null
                            }
                        }
                    },
            )
        }
        held?.let(letters::getOrNull)?.let { jump ->
            LetterBubble(
                jump.letter,
                Modifier.align(Alignment.TopEnd).offset {
                    val y = thumbY() + thumbHalf - Bubble.toPx() / 2
                    IntOffset(-BubbleEndInset.roundToPx(), y.roundToInt())
                },
            )
        }
    }
}

@Composable
private fun LetterSteps(letters: List<LetterJump>, current: Int, onJump: (Int) -> Unit, modifier: Modifier) {
    val label = stringResource(R.string.library_scrubber)
    Box(
        modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = letters[current].letter
            progressBarRangeInfo = ProgressBarRangeInfo(
                current.toFloat(),
                0f..letters.lastIndex.toFloat(),
                (letters.size - 2).coerceAtLeast(0),
            )
            setProgress { target ->
                onJump(target.roundToInt().coerceIn(0, letters.lastIndex))
                true
            }
        },
    )
}

@Composable
private fun LetterBubble(letter: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.headlineSmall
    Box(
        modifier
            .wrapContentWidth(Alignment.End, unbounded = true)
            .size(Bubble)
            .background(colors.surfaceContainerHigh, Shapes.Circle),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = style, color = colors.onSurface, modifier = Modifier.centreOnGlyphs(letter, style))
    }
}

@Immutable
data class LetterJump(val letter: String, val index: Int)

/** Shorter lists (about three screens of rows) need no scrubber. */
const val SCRUBBER_MIN_ITEMS = 30

/** Music Assistant's `sort_name` already moves a leading "The" to the end. */
fun letterJumps(sortNames: List<String>): List<LetterJump> {
    if (sortNames.size < SCRUBBER_MIN_ITEMS) return emptyList()
    val seen = HashSet<String>()
    val jumps = ArrayList<LetterJump>()
    sortNames.forEachIndexed { i, name ->
        val letter = indexLetter(name)
        if (seen.add(letter)) jumps += LetterJump(letter, i)
    }
    return if (jumps.size < 2) emptyList() else jumps
}

internal fun indexLetter(name: String): String {
    val first = name.trimStart().firstOrNull() ?: return "#"
    // NFD puts the base letter first: "Élodie" files under E.
    val base = Normalizer.normalize(first.toString(), Normalizer.Form.NFD).first()
    return if (base.isLetter()) base.uppercaseChar().toString() else "#"
}

private const val HEADER_ITEMS = 1
