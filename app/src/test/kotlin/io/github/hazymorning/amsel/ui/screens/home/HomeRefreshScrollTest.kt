package io.github.hazymorning.amsel.ui.screens.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.sample.HomeSample
import io.github.hazymorning.amsel.testing.inkSpan
import io.github.hazymorning.amsel.testing.sameAs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
class HomeRefreshScrollTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val home = RefreshingHome(compose)
    private val px get() = home.px

    private fun scrollAway() =
        home.list.performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.6f, durationMillis = 600) }

    // Scrolled while it refreshes, Home first closes the room under the finger and only then scrolls itself.
    @Test fun scrollingWhileItRefreshesTakesTheDiscAwayWithTheRoom() {
        home.show(home.long)
        home.statusBar()
        val rest = home.headingTop()
        val line = home.firstLine()
        home.refreshing(true)
        val open = home.headingTop() - rest
        assertFalse(home.stripShown())
        home.list.performTouchInput { down(center) }
        var whole = 0
        var cut = 0
        for (step in 1..30) {
            home.list.performTouchInput { moveBy(Offset(0f, -6.dp.toPx())) }
            compose.waitForIdle()
            val now = home.headingTop() - rest
            if (now <= 0f) break
            assertEquals(0f, home.scrolled(), 0f)
            assertEquals("step $step", now < open, home.stripShown())
            val disc = home.discRiding(line + now.roundToInt()) ?: continue
            if (disc.count() >= RefreshingHome.Disc.value * px - 1.5f) whole++ else cut++
        }
        home.list.performTouchInput { moveBy(Offset(0f, -100.dp.toPx())) }
        compose.waitForIdle()
        assertTrue("whole $whole, cut $cut", whole >= 3 && cut >= 3)
        assertTrue(home.scrolled() > 0f)
        home.list.performTouchInput { up() }
    }

    @Test fun aRefreshEndingAwayFromTheTopMovesNothing() {
        home.show(home.long.copy(refreshing = true))
        home.statusBar()
        home.list.performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.4f) }
        compose.waitForIdle()
        assertTrue(home.scrolled() > 0f)
        val during = home.screen()
        compose.mainClock.autoAdvance = false
        home.state = home.state.copy(refreshing = false)
        repeat(FRAMES) { frame ->
            compose.mainClock.advanceTimeByFrame()
            assertTrue("frame $frame", during.sameAs(home.screen()))
        }
    }

    @Test fun aRefreshEndingWithItsRoomShutShowsNoDisc() {
        home.show(home.long)
        home.statusBar()
        val line = home.firstLine()
        home.refreshing(true)
        scrollAway()
        compose.waitForIdle()
        home.list.performScrollToIndex(0)
        assertEquals(line, home.firstLine())
        compose.mainClock.autoAdvance = false
        home.state = home.state.copy(refreshing = false)
        repeat(FRAMES) { frame ->
            compose.mainClock.advanceTimeByFrame()
            val pixels = home.screen()
            assertNull("frame $frame", pixels.inkSpan(x = pixels.width / 2, rows = home.bar until line, home.paper))
        }
    }

    @Test fun theDiscNeverShowsOverTheStatusBar() {
        home.show(home.long)
        home.statusBar()
        val line = home.firstLine()
        home.refreshing(true)
        compose.mainClock.autoAdvance = false
        home.list.performTouchInput {
            down(center)
            moveBy(Offset(0f, -viewConfiguration.touchSlop))
            moveBy(Offset(0f, -44.dp.toPx()))
        }
        compose.mainClock.advanceTimeByFrame()
        val pixels = home.screen()
        val disc = pixels.inkSpan(x = pixels.width / 2, rows = home.bar until line + (20 * px).roundToInt(), home.paper)
        assertEquals(20f, (disc?.count() ?: 0) / px, 1f)
        assertNull(pixels.inkSpan(x = pixels.width / 2, rows = 0 until home.bar - 2, home.paper))
        compose.mainClock.autoAdvance = true
        home.list.performTouchInput { up() }
    }

    @Test fun theStatusStripShowsOnceHomeHasGoneUnderIt() {
        home.show(home.long)
        home.statusBar()
        assertFalse(home.stripShown())
        scrollAway()
        compose.waitForIdle()
        assertTrue(home.stripShown())
        home.list.performScrollToIndex(0)
        assertFalse(home.stripShown())
        home.refreshing(true)
        assertFalse(home.stripShown())
        home.list.performTouchInput {
            down(center)
            moveBy(Offset(0f, -viewConfiguration.touchSlop))
            moveBy(Offset(0f, -10.dp.toPx()))
        }
        compose.waitForIdle()
        assertTrue(home.stripShown())
        home.list.performTouchInput {
            advanceEventTime(500)
            up()
        }
        compose.waitForIdle()
        assertFalse(home.stripShown())
        home.refreshing(false)
        assertFalse(home.stripShown())
    }

    @Test fun aRefreshStartedAwayFromTheTopMovesNothing() {
        home.show(home.long)
        home.statusBar()
        home.list.performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.4f) }
        compose.waitForIdle()
        val before = home.screen()
        home.refreshing(true)
        assertTrue(before.sameAs(home.screen()))
        compose.onNodeWithContentDescription("Refreshing").assertExists()
        home.refreshing(false)
        assertTrue(before.sameAs(home.screen()))
    }

    @Test fun aRoomBegunAwayOpensOnlyUnderTheFinger() {
        home.show(home.long)
        val rest = home.headingTop()
        scrollAway()
        compose.waitForIdle()
        home.refreshing(true)
        home.dragDownSteadily(steps = 100)
        assertEquals(64f, (home.headingTop() - rest) / px, 0.5f)
        home.list.performTouchInput { up() }
    }

    @Test fun aJumpAwayLeavesTheRoomBehind() {
        home.show(home.long)
        val rest = home.headingTop()
        val second = HomeSample.home.visible.size
        home.list.performScrollToIndex(second)
        val jumped = home.headingTop()
        home.list.performScrollToIndex(0)
        home.refreshing(true)
        home.list.performScrollToIndex(second)
        assertEquals(jumped, home.headingTop(), 0.5f * px)
        home.dragDownSteadily(steps = 100)
        home.list.performTouchInput {
            advanceEventTime(500)
            up()
        }
        home.dragDownSteadily(steps = 60)
        assertEquals(64f, (home.headingTop() - rest) / px, 0.5f)
        home.list.performTouchInput { up() }
    }

    @Test fun aJumpAwayWhileItRefreshesShowsNoDisc() {
        home.show(home.long)
        home.statusBar()
        val second = HomeSample.home.visible.size
        home.list.performScrollToIndex(second)
        val without = home.screen()
        home.list.performScrollToIndex(0)
        home.refreshing(true)
        home.list.performScrollToIndex(second)
        assertTrue(without.sameAs(home.screen()))
    }

    @Test fun backAtTheTopTheRoomOpensAgain() {
        home.show(home.long)
        home.statusBar()
        val rest = home.headingTop()
        home.refreshing(true)
        home.list.performTouchInput { swipeUp(startY = bottom * 0.6f, endY = bottom * 0.5f, durationMillis = 400) }
        compose.waitForIdle()
        assertTrue(home.headingTop() - rest < 0f)
        home.list.performTouchInput { swipeDown(startY = top + 1f, endY = bottom * 0.6f, durationMillis = 600) }
        compose.waitForIdle()
        assertEquals(64f, (home.headingTop() - rest) / px, 0.5f)
    }

    @Test fun afterAJumpBackARefreshOpensTheRoom() {
        home.show(home.long)
        val rest = home.headingTop()
        scrollAway()
        home.list.performScrollToIndex(0)
        home.refreshing(true)
        assertEquals(64f, (home.headingTop() - rest) / px, 0.5f)
    }

    @Test fun afterAJumpBackAPullOpensTheRoom() {
        home.show(home.long)
        val rest = home.headingTop()
        scrollAway()
        home.list.performScrollToIndex(0)
        home.pullHalfway()
        assertEquals(32f, (home.headingTop() - rest) / px, 1f)
        home.list.performTouchInput { up() }
    }

    @Test fun aRoomLeftPartOpenSettles() {
        home.show(HomeSample.home)
        val rest = home.headingTop()
        home.refreshing(true)
        fun leaveOpen(by: Float): Float {
            home.list.performTouchInput {
                down(center)
                moveBy(Offset(0f, -viewConfiguration.touchSlop))
                moveBy(Offset(0f, -by.dp.toPx()))
            }
            compose.waitForIdle()
            val left = (home.headingTop() - rest) / px
            home.list.performTouchInput {
                advanceEventTime(500)
                up()
            }
            compose.waitForIdle()
            return left
        }
        assertEquals(44f, leaveOpen(20f), 1f)
        assertEquals(64f, (home.headingTop() - rest) / px, 0.5f)
        assertEquals(24f, leaveOpen(40f), 1f)
        assertEquals(0f, (home.headingTop() - rest) / px, 0.5f)
        assertEquals(0f, home.scrolled(), 0f)
    }

    private companion object {
        const val FRAMES = 40
    }
}
