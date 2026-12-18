package io.github.hazymorning.amsel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.hazymorning.amsel.testing.longestGap
import io.github.hazymorning.amsel.ui.theme.Sizes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SpinnerTest {
    @get:Rule val compose = createComposeRule()

    private var progress by mutableFloatStateOf(0f)

    // The pull refreshes only once it reaches its threshold, so the ring may not look whole before.
    @Test fun theRingClosesOnlyWhenFull() {
        compose.setContent {
            Box(Modifier.background(Color.White).testTag(RING)) {
                Spinner(color = Color.Black, progress = { progress })
            }
        }
        assertTrue(gapAt(0.985f) >= 2f)
        assertEquals(0f, gapAt(1f), 0f)
        assertEquals(176f, gapAt(0.5f), 4f)
    }

    // The gap left at [filled], in degrees, along the middle of the ring's line.
    private fun gapAt(filled: Float): Float {
        progress = filled
        compose.waitForIdle()
        val ring = compose.onNodeWithTag(RING).captureToImage().toPixelMap()
        val px = compose.density.density
        val radius = (Sizes.Icon.value - Sizes.SpinnerStroke.value) / 2f * px
        return ring.longestGap(Offset(ring.width / 2f, ring.height / 2f), radius, Color.White)
    }

    private companion object {
        const val RING = "ring"
    }
}
