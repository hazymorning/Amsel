package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.sample.PlayerSample
import io.github.hazymorning.amsel.sample.SpokenSample
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A book's chapters held sideways, more than the sheet can show, the seventh playing. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w891dp-h411dp-xxhdpi")
class ChaptersSheetTest {
    @get:Rule val compose = createComposeRule()

    private val chapters = SpokenSample.chapters

    // Two up: the chapter before the playing one stands whole under the top's fade, which holds the one before it.
    @Test fun theChaptersOpenWithTheOneBeforeThePlayingChapterWhole() {
        val book = PlayerSample.book.copy(positionMs = chapters[6].startMs + 1000, isPlaying = false)
        compose.setContent {
            AmselTheme { Box(Modifier.fillMaxWidth().height(SHEET)) { ChaptersSheetContent(book, onPick = {}) } }
        }
        val list = compose.onNode(hasScrollAction()).getBoundsInRoot()
        val faded = compose.onNodeWithText(chapters[4].title).getBoundsInRoot()
        val before = compose.onNodeWithText(chapters[5].title).getBoundsInRoot()
        assertEquals(list.top.value, faded.top.value, 0.5f)
        assertEquals((list.top + Sizes.CompactRowHeight).value, before.top.value, 0.5f)
    }

    private companion object {
        // The window less the sheet's top frame, which its handle holds.
        val SHEET = 411.dp - Space.SheetEdge
    }
}
