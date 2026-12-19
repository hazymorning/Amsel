package io.github.hazymorning.amsel.ui.screens.home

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
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.sample.HomeSample
import io.github.hazymorning.amsel.testing.firstInk
import io.github.hazymorning.amsel.testing.inkSpan
import io.github.hazymorning.amsel.testing.statusBar
import io.github.hazymorning.amsel.testing.stripShown
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** Home in the light theme with a Refresh that counts, and what the pull's tests read off it, in pixels. */
internal class RefreshingHome(private val compose: AndroidComposeTestRule<*, out ComponentActivity>) {
    var refreshed = 0
        private set

    var state by mutableStateOf(HomeSample.home)
    var paper = Color.Unspecified
        private set
    var discTone = Color.Unspecified
        private set
    var ringTone = Color.Unspecified
        private set

    // Twice the sample's sections, so Home is longer than the screen.
    val long = HomeSample.home.copy(
        sections = HomeSample.home.sections + HomeSample.home.sections.map { it.copy(id = it.id + "+") },
    )

    val px get() = compose.density.density

    /** The status bar's height; none until a test gives the window one. */
    var bar = 0
        private set

    fun show(home: HomeUiState) {
        state = home
        compose.setContent {
            AmselTheme(ThemeMode.Light) {
                paper = MaterialTheme.colorScheme.surface
                discTone = MaterialTheme.colorScheme.surfaceContainerLow
                ringTone = MaterialTheme.colorScheme.onSurfaceVariant
                Surface(Modifier.fillMaxSize(), color = paper) {
                    HomeScreen(
                        state,
                        onOpen = { _, _ -> },
                        onMore = {},
                        onSeeAll = {},
                        onOpenWebUi = {},
                        onRefresh = { refreshed++ },
                    )
                }
            }
        }
    }

    fun statusBar() {
        compose.statusBar(StatusBar)
        bar = (StatusBar.value * px).roundToInt()
    }

    val list get() = compose.onAllNodes(hasScrollAction()).onFirst()

    fun pull() = list.performTouchInput { swipeDown(startY = top + 1f, endY = bottom * 0.8f) }

    fun refreshing(on: Boolean) {
        state = state.copy(refreshing = on)
        compose.waitForIdle()
    }

    fun screen(): PixelMap = compose.onRoot().captureToImage().toPixelMap()

    // The top of the capitals of Home's first line, "Recently played", read off its flat-topped R at the margin:
    // the l's ascender stands above it.
    fun firstLine(): Int {
        val margin = (Keyline.Margin.value * px).roundToInt()
        return screen().firstInk(paper, from = bar, columns = margin until margin + (4 * px).roundToInt())
    }

    fun headingTop() = compose.onAllNodesWithText("Recently played").onFirst().getUnclippedBoundsInRoot().top.value * px

    // How far Home has scrolled from its top; nothing while it stands down.
    fun scrolled() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    // The disc is drawn in the room alone: between the status bar and Home's first line [line], equally far from
    // both, and never over Home. [line] is in pixels; null where no disc shows.
    fun discUnder(line: Int): IntRange? {
        val pixels = screen()
        val disc = pixels.inkSpan(x = pixels.width / 2, rows = bar until line, paper) ?: return null
        assertTrue("under the status bar", disc.first > bar)
        assertTrue("above Home's first line", disc.last < line - 1)
        assertEquals("midway", (disc.first - bar).toFloat(), (line - 1 - disc.last).toFloat(), 1.5f)
        return disc
    }

    // The disc as the room scrolls away with Home: whole, or cut where it goes under the status bar, its foot as far
    // over Home's first line [line] as at rest. [line] is in pixels; null where no disc shows.
    fun discRiding(line: Int): IntRange? {
        val pixels = screen()
        val disc = pixels.inkSpan(x = pixels.width / 2, rows = bar until line, paper) ?: return null
        assertEquals("as far over Home as at rest", (line - 1 - Gap.value * px), disc.last.toFloat(), 1.5f)
        return disc
    }

    fun stripShown() = screen().stripShown(bar, paper)

    // Drags Home down from its top edge 6 at a time, the finger kept down; Home never moves further than it.
    fun dragDownSteadily(steps: Int) {
        list.performTouchInput { down(Offset(centerX, top + 1f)) }
        var before = headingTop()
        repeat(steps) { step ->
            list.performTouchInput { moveBy(Offset(0f, 6.dp.toPx())) }
            compose.waitForIdle()
            val now = headingTop()
            assertTrue("step $step moved ${(now - before) / px}", now - before <= 6.5f * px)
            before = now
        }
    }

    companion object {
        private val StatusBar = 24.dp

        // Between the disc and Home's first line while it refreshes, as between the status bar and the disc.
        val Gap = 24.dp

        val Disc = 40.dp
    }
}
