package io.github.hazymorning.amsel.ui.screens.library

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.sample.LibrarySampleData
import io.github.hazymorning.amsel.sample.SampleData
import io.github.hazymorning.amsel.testing.firstInk
import io.github.hazymorning.amsel.testing.inkSpan
import io.github.hazymorning.amsel.testing.statusBar
import io.github.hazymorning.amsel.testing.stripShown
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Library's pull: the room for the disc is the top of the page, under its title. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class LibraryRefreshTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(LibraryUiState(LibraryKind.Playlists, items = LibrarySampleData.playlists))
    private var paper = Color.Unspecified
    private val px get() = compose.density.density

    private val artists = LibrarySampleData.artistsAToZ
    private val aToZ = LibraryUiState(
        LibraryKind.Artists,
        LibrarySort.AToZ,
        artists,
        letters = letterJumps(artists.map { LibrarySampleData.sortName(it.title) }),
    )
    private val albums = LibraryUiState(LibraryKind.Albums, items = SampleData.albums)

    private fun show() = compose.setContent {
        AmselTheme(ThemeMode.Light) {
            paper = MaterialTheme.colorScheme.surface
            Surface(Modifier.fillMaxSize(), color = paper) {
                LibraryScreen(state, {}, {}, {}, {}, {}, {}, onRefresh = {})
            }
        }
    }

    private fun refreshing(on: Boolean) {
        state = state.copy(refreshing = on)
        compose.waitForIdle()
    }

    private fun screen() = compose.onRoot().captureToImage().toPixelMap()

    private val list get() = compose.onNode(hasScrollToIndexAction())

    // The top of the title's capitals, read off the flat top of the P of "Playlists" at the margin.
    private fun capsTop(bar: Int): Int {
        val margin = (Keyline.Margin.value * px).roundToInt()
        return screen().firstInk(paper, from = bar, columns = margin until margin + (4 * px).roundToInt())
    }

    // Jumps to the item [title], as the letter scrubber does, and gives where it lands.
    private fun jumpTo(title: String): Float {
        val index = 1 + state.items.indexOfFirst { it.title == title }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
        compose.waitForIdle()
        return compose.onNodeWithText(title).getUnclippedBoundsInRoot().top.value
    }

    // The title's capitals stand 16 under the status bar; while it refreshes they stand 56 lower, and the disc
    // waits midway between, under no top bar.
    @Test fun whileItRefreshesTheLibraryMakesRoomForTheDisc() {
        show()
        compose.statusBar(24.dp)
        val bar = (24 * px).roundToInt()
        val rest = capsTop(bar)
        assertEquals(16f, (rest - bar) / px, 0.5f)
        refreshing(true)
        val line = capsTop(bar)
        assertEquals(56f, (line - rest) / px, 0.5f)
        val pixels = screen()
        val disc = pixels.inkSpan(x = pixels.width / 2, rows = bar until line, paper) ?: error("no disc")
        assertEquals(16f, (disc.first - bar) / px, 1f)
        assertEquals(40f, (disc.last + 1 - disc.first) / px, 1f)
    }

    // As on Home, the status strip shows once the list has gone under it, or while it refreshes the room above it;
    // while the title still shows, the strip has no bar under it.
    @Test fun theStatusStripShowsOnceTheLibraryHasGoneUnderIt() {
        state = aToZ
        show()
        compose.statusBar(24.dp)
        val bar = (24 * px).roundToInt()
        fun shown() = screen().stripShown(bar, paper)
        fun upBy(dp: Int) = list.performTouchInput {
            down(center)
            moveBy(Offset(0f, -viewConfiguration.touchSlop))
            moveBy(Offset(0f, -dp.dp.toPx()))
        }
        assertFalse(shown())
        upBy(10)
        compose.waitForIdle()
        assertTrue(shown())
        list.performTouchInput {
            advanceEventTime(500)
            up()
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        assertFalse(shown())
        refreshing(true)
        assertFalse(shown())
        upBy(10)
        compose.waitForIdle()
        assertTrue(shown())
        list.performTouchInput { up() }
    }

    // A jump while it refreshes lands where it would without one, in a list as in a grid of covers: the room stays
    // at the top of the page.
    @Test fun aJumpWhileItRefreshesLandsAsWithoutOne() {
        show()
        for ((library, title) in listOf(aToZ to "Jun Takeda", albums to "Undertow")) {
            state = library
            val landed = jumpTo(title)
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
            refreshing(true)
            assertEquals(library.kind.name, landed, jumpTo(title), 0.5f)
            refreshing(false)
        }
    }
}
