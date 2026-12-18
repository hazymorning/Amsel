package io.github.hazymorning.amsel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.hazymorning.amsel.testing.fade
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.Sizes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Rows alike in a sheet too short for them, scrolled whole ([sheetScroll]) or as a list ([sheetEdges]). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SheetEdgesTest {
    @get:Rule val compose = createComposeRule()

    private val list = LazyListState()

    private fun sheet(height: Dp, content: @Composable () -> Unit) = compose.setContent {
        AmselTheme {
            Box(Modifier.fillMaxWidth().height(height).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                content()
            }
        }
    }

    private fun scrolled(height: Dp) = sheet(height) {
        Column(Modifier.sheetScroll(end = FRAME)) { repeat(ROWS) { ListRow(TITLE, onClick = {}) } }
    }

    private fun listed(height: Dp) = sheet(height) {
        Column(Modifier.padding(bottom = FRAME)) {
            LazyColumn(Modifier.sheetEdges(list), state = list) { items(ROWS) { ListRow(TITLE, onClick = {}) } }
        }
    }

    private fun pixels(): PixelMap = compose.onRoot().captureToImage().toPixelMap()

    private fun px(dp: Dp): Float = dp.value * compose.density.density

    /** Each row in sight, in pixels. */
    private fun rows(): List<Rect> =
        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { Rect(it.positionInRoot, it.size.toSize()) }

    private fun foot(): Float = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot.bottom

    // Past the last row lies only the frame under it: nothing follows, so the row shows as strong as the first.
    @Test fun aSheetLongerThanItsWindowByLessThanItsFrameLeavesItsLastRowClear() {
        scrolled(ROW * ROWS + FRAME / 2)
        val scroll = compose.onNode(hasScrollAction()).fetchSemanticsNode()
        assertEquals(px(FRAME / 2), scroll.config[SemanticsProperties.VerticalScrollAxisRange].maxValue(), 1f)
        val rows = rows()
        assertEquals(ROWS, rows.size)
        assertEquals(0f, pixels().fade(rows.last(), reference = rows.first()), 0.01f)
    }

    @Test fun aSheetShowsNoSliceOfTheWordsItCuts() {
        scrolled(ROW * (ROWS - 1) + ROW / 2)
        assertNoSliceAtTheFoot()
    }

    @Test fun aListShowsNoSliceOfTheWordsItCuts() {
        listed(ROW * (ROWS - 1) + ROW / 2 + FRAME)
        assertNoSliceAtTheFoot()
    }

    // Cut between two rows, the last one in sight would read as the list's end: it fades, as more follows.
    @Test fun aListCutBetweenTwoRowsFadesTheLastInSight() {
        listed(ROW * (ROWS - 1) + FRAME)
        val rows = rows()
        assertEquals(ROWS - 1, rows.size)
        val faded = pixels().fade(rows.last(), reference = rows.first())
        assertTrue("the last row in sight is %.2f faded".format(faded), faded > MIN_FADE)
    }

    @Test fun atItsEndAListShowsItsLastRowClear() {
        listed(ROW * (ROWS - 1) + ROW / 2 + FRAME)
        compose.onNode(hasScrollAction()).performScrollToIndex(ROWS - 1)
        compose.waitForIdle()
        val rows = rows()
        assertEquals(foot(), rows.last().bottom, 1f)
        assertEquals(0f, pixels().fade(rows.last(), reference = rows[rows.size - 3]), 0.01f)
    }

    // The foot runs through the middle of the last row's words, where they hold the most ink; within a dp of it,
    // none of that shows.
    private fun assertNoSliceAtTheFoot() {
        val foot = foot()
        val words = compose.onAllNodes(hasText(TITLE), useUnmergedTree = true).fetchSemanticsNodes()
            .map { Rect(it.positionInRoot, it.size.toSize()) }
            .single { it.top < foot && it.bottom > foot }
        assertEquals(words.center.y, foot, words.height / 4)
        val pixels = pixels()
        val slice = Rect(0f, foot - px(1.dp), pixels.width.toFloat(), foot)
        val faded = pixels.fade(slice, reference = rows().first())
        assertTrue("the slice at the foot is %.2f faded".format(faded), faded > 0.95f)
    }

    private companion object {
        const val ROWS = 8
        const val TITLE = "The Ship"
        val ROW = Sizes.CompactRowHeight

        // As the frames under the sheets' last rows run: the 32 of the sheet's edge, less what a row keeps of it.
        val FRAME = 24.dp

        // Its strongest ink, at its capitals, about two thirds of a row above the foot, under a fade a row long.
        const val MIN_FADE = 0.15f
    }
}
