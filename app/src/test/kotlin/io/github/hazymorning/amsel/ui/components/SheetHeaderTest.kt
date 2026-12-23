package io.github.hazymorning.amsel.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SheetHeaderTest {
    @get:Rule val compose = createComposeRule()

    private fun show(name: String, width: Dp) = compose.setContent {
        AmselTheme { Box(Modifier.width(width)) { SheetHeader("Lautstärke", name = name) } }
    }

    private fun DpRect.lines(): Int = ((bottom - top) / LINE).roundToInt()

    private fun bounds(text: String): DpRect = compose.onNodeWithText(text).getBoundsInRoot()

    @Test fun aTitleAndItsSpeakerShareALineWhereTheyFit() {
        show("Dieses Handy", 360.dp)
        assertEquals(1, bounds("Lautstärke · Dieses Handy").lines())
    }

    @Test fun aSpeakerThatDoesNotFitBesideTheTitleStandsUnderIt() {
        show("Schlafzimmer +2", 240.dp)
        assertEquals(2, bounds("Lautstärke · Schlafzimmer +2").lines())
    }

    private companion object {
        val LINE = 28.dp
    }
}
