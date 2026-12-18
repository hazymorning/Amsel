package io.github.hazymorning.amsel.ui.components

import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class ListeningTest {
    @get:Rule val compose = createComposeRule()

    // Where the exact time has no room, it is rounded to the hour and still says it is what is left.
    @Test fun aTimeLeftRoundedToTheHourStillSaysItIsLeft() {
        var shown = emptyList<String>()
        compose.setContent {
            shown = listOf(13 * HOUR + 38 * MINUTE, HOUR + 29 * MINUTE, 2 * HOUR, 45 * MINUTE)
                .map { leftText(it, wholeHours = true) }
        }
        assertEquals(listOf("Noch 14\u00A0Std.", "Noch 1\u00A0Std.", "Noch 2\u00A0Std.", "Noch 45\u00A0Min."), shown)
    }

    private companion object {
        const val MINUTE = 60
        const val HOUR = 60 * MINUTE
    }
}
