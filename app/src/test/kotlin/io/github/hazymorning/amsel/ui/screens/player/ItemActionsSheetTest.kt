package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.sample.PlayerSample
import io.github.hazymorning.amsel.testing.fade
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.model.ItemAction
import io.github.hazymorning.amsel.ui.model.ItemActionsUiState
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.Space
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Now Playing's menu for a book, held sideways: taller than the sheet, which holds the window less its top. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w891dp-h411dp-xxhdpi")
class ItemActionsSheetTest {
    @get:Rule val compose = createComposeRule()

    private val book = PlayerSample.book.copy(downloadable = true)

    private val state = (book.moreTarget() as ActionTarget.Media).let {
        ItemActionsUiState.forMedia(it.item, pinned = false, context = it.context)
    }

    private var under = 0.dp

    private fun show() = compose.setContent {
        AmselTheme {
            under = rowGlyphBottom(RowLead.GlyphUnderCover, twoLines = false)
            Box(Modifier.fillMaxWidth().height(SHEET).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                ItemActionsSheetContent(state, onAction = {})
            }
        }
    }

    /** Each action's row, in the menu's order, in pixels, where it lies whether in sight or not. */
    private fun rows(): List<Rect> =
        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { Rect(it.positionInRoot, it.size.toSize()) }

    @Test fun theMenuOffersToPinTheBookToHome() {
        assertEquals(ItemAction.PinToHome, state.actions.last())
        assertTrue(ItemAction.Download in state.actions)
    }

    // Cut between two rows, the last one in sight would read as the menu's end: it fades, as more follows.
    @Test fun theLastRowInSightFadesWhileMoreFollows() {
        show()
        val rows = rows()
        assertEquals(state.actions.size, rows.size)
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val shown = rows.filter { it.bottom <= SHEET.value * compose.density.density }
        assertTrue("every row shows", shown.size < rows.size)
        val faded = pixels.fade(shown.last(), reference = shown.first())
        assertTrue("the last row in sight is %.2f faded".format(faded), faded > MIN_FADE)
    }

    // At its end, the last row stands whole and unfaded, its glyphs the sheet's frame above the foot.
    @Test fun atItsEndTheMenuShowsItsLastRowWhole() {
        show()
        repeat(3) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp() } }
        compose.waitForIdle()
        val rows = rows()
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(0f, pixels.fade(rows.last(), reference = rows[rows.size - 3]), 0.03f)
        val bottom = rows.last().bottom / compose.density.density
        assertEquals((SHEET - Space.SheetEdge).value, bottom - under.value, 1f)
    }

    private companion object {
        // The window less the sheet's top frame, which its handle holds.
        val SHEET = 411.dp - Space.SheetEdge

        // Its strongest ink, at its capitals, two thirds of a row above the foot.
        const val MIN_FADE = 0.15f
    }
}
