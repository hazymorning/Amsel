package io.github.hazymorning.amsel.ui.screens.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.sample.HomeSample
import io.github.hazymorning.amsel.sample.SpokenSample
import io.github.hazymorning.amsel.testing.differs
import io.github.hazymorning.amsel.testing.inkAround
import io.github.hazymorning.amsel.testing.inkSpan
import io.github.hazymorning.amsel.testing.lineAcross
import io.github.hazymorning.amsel.testing.longestGap
import io.github.hazymorning.amsel.ui.theme.Sizes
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HomeRefreshTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val home = RefreshingHome(compose)
    private val px get() = home.px

    // Runs the Refresh action of what shows [text], if it offers one.
    private fun refreshesFrom(text: String): Boolean {
        home.list.performScrollToNode(hasText(text))
        val before = home.refreshed
        val node = compose.onAllNodesWithText(text).onFirst().fetchSemanticsNode()
        val actions = node.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        actions.singleOrNull { it.label == "Refresh" }?.action?.invoke()
        return home.refreshed == before + 1
    }

    private fun newBooksAs(layout: SectionLayout) =
        HomeUiState(listOf(SectionUi("s", SectionOption.NewAudiobooks, layout, SpokenSample.newBooks)))

    @Test fun aPullAtHomesTopRefreshesIt() {
        home.show(HomeSample.home)
        home.pull()
        compose.waitForIdle()
        assertEquals(1, home.refreshed)
    }

    @Test fun whileItRefreshesTheCircleSpinsAndSaysSo() {
        home.show(HomeSample.home.copy(refreshing = true))
        compose.onNodeWithContentDescription("Refreshing").assertExists()
    }

    // Home stands down to leave the disc a room of its own: 24 under the status bar and 24 above Home's first line.
    @Test fun whileItRefreshesHomeMakesRoomForTheDisc() {
        home.show(HomeSample.home)
        home.statusBar()
        val rest = home.headingTop()
        val line = home.firstLine()
        assertEquals(24f, (line - home.bar) / px, 0.5f)
        home.refreshing(true)
        val room = home.headingTop() - rest
        assertEquals(64f, room / px, 0.5f)
        val disc = home.discUnder(line + room.roundToInt()) ?: error("no disc")
        assertEquals(24f, (disc.first - home.bar) / px, 1f)
        assertEquals(40f, (disc.last + 1 - disc.first) / px, 1f)
    }

    // The disc grows solid, its tone never faded into the page.
    @Test fun halfwayDownTheDiscIsSolid() {
        home.show(HomeSample.home)
        val rest = home.headingTop()
        home.list.performTouchInput {
            down(Offset(centerX, top + 1f))
            moveBy(Offset(0f, viewConfiguration.touchSlop))
            moveBy(Offset(0f, 64.dp.toPx()))
        }
        compose.waitForIdle()
        assertEquals(32f, (home.headingTop() - rest) / px, 1f)
        val pixels = home.screen()
        val middle = pixels[pixels.width / 2, ((24f + 32f) / 2f * px).roundToInt()]
        assertFalse(middle.differs(home.discTone))
        home.list.performTouchInput { up() }
    }

    // Half way down the disc and its ring are half grown, the ring's line still of the one weight of every line.
    @Test fun halfwayDownTheRingKeepsItsLine() {
        home.show(HomeSample.home)
        home.list.performTouchInput {
            down(Offset(centerX, top + 1f))
            moveBy(Offset(0f, viewConfiguration.touchSlop))
            moveBy(Offset(0f, 64.dp.toPx()))
        }
        compose.waitForIdle()
        val pixels = home.screen()
        // The disc's centre stands midway in the room of 32 under Home's first line, 24 under the top.
        val centre = Offset(pixels.width / 2f, (24f + 32f) / 2f * px)
        val disc = pixels.inkSpan(x = pixels.width / 2, rows = 0 until (56 * px).roundToInt(), home.paper)
        assertEquals(20f, (disc?.count() ?: 0) / px, 1f)
        // Its arc has filled past three o'clock, where the row through its centre crosses the line square on.
        val line = pixels.lineAcross(centre, (10 * px).roundToInt(), home.discTone, home.ringTone)
        assertEquals(Sizes.SpinnerStroke.value, line / px, 0.15f)
        home.list.performTouchInput { up() }
    }

    // A pull taken back gives the rest of the finger's way up to Home's own scroll, all of it.
    @Test fun aPullTakenBackScrollsHomeOnUnderTheFinger() {
        home.show(home.long)
        val rest = home.headingTop()
        home.list.performTouchInput {
            down(Offset(centerX, top + 1f))
            moveBy(Offset(0f, viewConfiguration.touchSlop))
            moveBy(Offset(0f, 32.dp.toPx()))
        }
        compose.waitForIdle()
        assertEquals(16f, (home.headingTop() - rest) / px, 1f)
        home.list.performTouchInput { moveBy(Offset(0f, -40.dp.toPx())) }
        compose.waitForIdle()
        assertEquals(-8f, (home.headingTop() - rest) / px, 0.5f)
        home.list.performTouchInput { up() }
    }

    // As a refresh ends, the disc shrinks away with its turning arc: in no frame does the ring close.
    @Test fun theDiscShrinksAwayTurning() {
        home.show(HomeSample.home)
        val rest = home.headingTop()
        home.refreshing(true)
        compose.mainClock.autoAdvance = false
        home.state = home.state.copy(refreshing = false)
        var seen = 0
        for (frame in 1..60) {
            compose.mainClock.advanceTimeByFrame()
            val room = (home.headingTop() - rest) / px
            if (room <= 0f) break
            if (room < 24f) continue
            val pixels = home.screen()
            val centre = Offset(pixels.width / 2f, (24f + room) / 2f * px)
            val radius = (Sizes.Icon.value * room / 64f - Sizes.SpinnerStroke.value) / 2f * px
            assertTrue("arc in frame $frame", pixels.inkAround(centre, radius, home.discTone) > 0.15f)
            val gap = pixels.longestGap(centre, radius, home.discTone)
            assertTrue("gap of $gap in frame $frame", gap > 230f)
            seen++
        }
        assertTrue("$seen frames", seen >= 3)
    }

    // TalkBack cannot pull, so a section's heading and items offer Refresh, whatever its layout.
    @Test fun talkBackRefreshesFromEveryHeadingAndItem() {
        home.show(newBooksAs(SectionLayout.entries.first()))
        val lacking = SectionLayout.entries.filterNot { layout ->
            home.state = newBooksAs(layout)
            listOf("New audiobooks", SpokenSample.newBooks.first().title).all(::refreshesFrom)
        }
        assertEquals(emptyList<SectionLayout>(), lacking)
    }

    @Test fun editHomeNeitherPullsNorOffersRefresh() {
        home.show(HomeSample.editing)
        home.pull()
        compose.waitForIdle()
        assertEquals(0, home.refreshed)
        compose.onAllNodes(OffersRefresh).assertCountEquals(0)
    }

    // A refresh still running when Edit Home opens stays out of its way, and Home stays where it is.
    @Test fun editHomeHidesARefreshStillRunning() {
        home.show(HomeSample.editing.copy(refreshing = true))
        compose.onNodeWithContentDescription("Refreshing").assertDoesNotExist()
    }

    private companion object {
        val OffersRefresh = SemanticsMatcher("offers Refresh") { node ->
            node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == "Refresh" }
        }
    }
}
