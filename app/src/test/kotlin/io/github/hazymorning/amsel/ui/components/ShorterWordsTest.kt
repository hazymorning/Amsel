package io.github.hazymorning.amsel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.testing.sameAs
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A line with shorter ones to take its place in turn, each in a width between two of them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ShorterWordsTest {
    @get:Rule val compose = createComposeRule()

    /** Shows the line with its shorter ones and, beside it, the one that should show, in each width. */
    private fun show() = compose.setContent {
        AmselTheme {
            val style = MaterialTheme.typography.bodyMedium
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val widths = LINES.map { with(density) { measurer.measure(it, style).size.width.toDp() } }
            // Half way between each line and the next shorter one; the last is too narrow for any.
            val room = LINES.indices.map { if (it == 0) widths[0] + 8.dp else (widths[it - 1] + widths[it]) / 2 } +
                widths.last() / 2
            Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                room.forEachIndexed { i, width ->
                    Line(LINES[0], LINES.drop(1), width, "shown$i")
                    Line(LINES[minOf(i, LINES.lastIndex)], emptyList(), width, "expected$i")
                }
            }
        }
    }

    @Composable
    private fun Line(text: String, shorter: List<String>, width: Dp, tag: String) = Box(Modifier.width(width)) {
        Words(text, MaterialTheme.typography.bodyMedium, Modifier.testTag(tag), shorter = shorter)
    }

    private fun shows(i: Int): Boolean = compose.onNodeWithTag("shown$i").captureToImage().toPixelMap()
        .sameAs(compose.onNodeWithTag("expected$i").captureToImage().toPixelMap())

    @Test fun theFirstShorterLineThatFitsTakesItsPlace() {
        show()
        LINES.indices.forEach { assertTrue("in room ${it + 1}", shows(it)) }
    }

    @Test fun whereNoneFitsTheLastIsCut() {
        show()
        assertTrue(shows(LINES.size))
    }

    @Test fun talkBackStillReadsTheWholeLine() {
        show()
        compose.onNodeWithTag("shown${LINES.lastIndex}").assertTextEquals(LINES[0])
    }

    private companion object {
        val LINES = listOf(
            "Herman Melville · 24\u00A0h 23\u00A0min left",
            "Herman Melville · 24\u00A0h left",
            "24\u00A0h 23\u00A0min left",
            "24\u00A0h left",
        )
    }
}
