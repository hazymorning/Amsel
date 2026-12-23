package io.github.hazymorning.amsel.ui.screens.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.sample.HomeSample
import io.github.hazymorning.amsel.testing.differs
import io.github.hazymorning.amsel.testing.statusBar
import io.github.hazymorning.amsel.testing.stripShown
import io.github.hazymorning.amsel.ui.components.LocalDockInset
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.Space
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertArrayEquals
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
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HomeSettingsFooterTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var opened = 0

    private val dockInset = mutableStateOf(Dock)

    private val inBar = mutableStateOf(false)

    private val home = mutableStateOf(HomeUiState())

    private fun show(state: HomeUiState, settingsInBar: Boolean = false) {
        home.value = state
        inBar.value = settingsInBar
        compose.setContent {
            AmselTheme {
                CompositionLocalProvider(LocalDockInset provides dockInset) {
                    TestHome(home.value, homeActions(settings = { open() }.takeUnless { inBar.value }))
                }
            }
        }
    }

    private fun open() {
        opened++
    }

    private val list get() = compose.onAllNodes(hasScrollAction()).onFirst()

    private val settings get() = compose.onNodeWithText("Settings")

    private val dockTop get() = foot(Dock)

    private fun foot(dock: Dp) = compose.onRoot().getUnclippedBoundsInRoot().bottom - dock

    @Test fun homeEndsWithSettingsWhileTheyHaveNoPlaceInTheBar() {
        show(HomeSample.home)
        assertTrue("Settings show before Home's end", settings.getUnclippedBoundsInRoot().top >= dockTop)
        list.performScrollToKey("settings")
        settings.assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        assertEquals(1, opened)
        assertEquals(dockTop, settings.getUnclippedBoundsInRoot().bottom)
    }

    @Test fun withSettingsInTheBarHomeEndsWithItsLastSection() {
        show(HomeSample.home, settingsInBar = true)
        repeat(4) { list.performTouchInput { swipeUp() } }
        settings.assertDoesNotExist()
    }

    @Test fun theWordsWaitWhileHomesEndRisesFromThem() {
        show(HomeSample.home)
        list.performScrollToKey("settings")
        val band = settings.getUnclippedBoundsInRoot()
        val words = middle()
        val back = with(Density(compose.density.density)) { BackBy.toPx() }
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -back) }
        compose.waitForIdle()
        assertEquals(band.top + BackBy, settings.getUnclippedBoundsInRoot().top)
        assertEquals(words.value, middle().value, 0.5f)
    }

    @Test fun aShortHomeHasSettingsAtItsFoot() {
        show(HomeUiState(listOf(HomeSample.home.sections[1])))
        settings.assertIsDisplayed()
        assertEquals(dockTop, settings.getUnclippedBoundsInRoot().bottom)
    }

    @Test fun settingsNeverRestInPart() {
        show(HomeUiState(listOf(HomeSample.home.sections[1])))
        val inPart = (0..200).map { (4 * it).dp }.filter { dock ->
            dockInset.value = dock
            compose.waitForIdle()
            val foot = foot(dock)
            val shown = compose.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty()
            val band = if (shown) settings.getUnclippedBoundsInRoot() else null
            band != null && band.top < foot - Rounding && abs((band.bottom - foot).value) > Rounding.value
        }
        assertEquals(emptyList<Dp>(), inPart)
    }

    @Test fun onceHomeOutgrowsTheScreenSettingsFollowItsEndAgain() {
        show(HomeSample.home)
        dockInset.value = ShortHomeInPart
        list.performScrollToKey("settings")
        val end = compose.onNodeWithText("New in your library").getUnclippedBoundsInRoot().top
        list.performScrollToIndex(0)
        home.value = HomeUiState(listOf(HomeSample.home.sections[1]))
        compose.waitForIdle()
        home.value = HomeSample.home
        list.performScrollToKey("settings")
        assertEquals(end, compose.onNodeWithText("New in your library").getUnclippedBoundsInRoot().top)
    }

    @Test fun pastASearchFieldSettingsRestWholeAtHomesEnd() {
        val search = SectionUi("search", SectionOption.Search, SectionLayout.Row)
        show(HomeUiState(listOf(search, HomeSample.home.sections[1])))
        val dock = generateSequence(0.dp) { it + 4.dp }.first { dock ->
            dockInset.value = dock
            compose.waitForIdle()
            abs((settings.getUnclippedBoundsInRoot().bottom - foot(dock)).value) >= Rounding.value
        }
        dockInset.value = dock + 40.dp
        compose.waitForIdle()
        assertTrue(settings.getUnclippedBoundsInRoot().top >= foot(dock + 40.dp) - Rounding)
        repeat(3) { list.performTouchInput { swipeUp() } }
        compose.waitForIdle()
        assertEquals(foot(dock + 40.dp).value, settings.getUnclippedBoundsInRoot().bottom.value, Rounding.value)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun aPressLightsTheWholeBandAndPressesTheWordsIn() {
        show(HomeUiState(listOf(HomeSample.home.sections[1])))
        val px = compose.density.density
        val band = settings.getUnclippedBoundsInRoot()
        val y = ((band.top.value + band.bottom.value) / 2f * px).roundToInt()
        val atRest = compose.onRoot().captureToImage().toPixelMap()
        settings.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(PRESS_MS)
        val pressed = compose.onRoot().captureToImage().toPixelMap()
        settings.performTouchInput { up() }
        assertTrue(pressed[0, y].differs(atRest[0, y]))
        assertTrue(pressed[pressed.width - 1, y].differs(atRest[pressed.width - 1, y]))
        val words = { pixels: PixelMap ->
            val ink = (0 until pixels.width).filter { pixels[it, y].differs(pixels[0, y]) }
            ink.last() - ink.first()
        }
        assertEquals(0.98f, words(pressed).toFloat() / words(atRest), 0.008f)
    }

    @Test fun aHomeWithNothingToShowStillEndsWithSettings() {
        show(HomeSample.offline)
        val message = compose.onNodeWithText(OFFLINE).assertIsDisplayed()
        val top = message.getUnclippedBoundsInRoot().top
        settings.assertIsDisplayed().performClick()
        assertEquals(1, opened)
        assertEquals(dockTop, settings.getUnclippedBoundsInRoot().bottom)
        inBar.value = true
        compose.waitForIdle()
        settings.assertDoesNotExist()
        assertEquals(top, message.getUnclippedBoundsInRoot().top)
    }

    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    @Test
    fun inAShortWindowNothingToShowScrollsOverSettings() {
        show(HomeSample.offline)
        compose.onNodeWithText("Retry").performScrollTo().assertIsDisplayed()
        settings.performScrollTo().assertIsDisplayed()
        assertGapAboveSettings()
        settings.performClick()
        assertEquals(1, opened)
    }

    @Config(qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 2f)
    @Test
    fun withLargeTextNothingToShowKeepsItsGapAboveSettings() {
        show(HomeSample.offline)
        settings.performScrollTo().assertIsDisplayed()
        assertGapAboveSettings()
    }

    @Test fun withNothingToShowSettingsNeverRestInPart() {
        show(HomeSample.offline)
        val message = compose.onNodeWithText(OFFLINE)
        val tops = mutableListOf<Dp>()
        val inPart = (0..200).map { (4 * it).dp }.filter { dock ->
            dockInset.value = dock
            compose.waitForIdle()
            tops += message.getUnclippedBoundsInRoot().top
            val foot = foot(dock)
            val band = settings.getUnclippedBoundsInRoot()
            band.top < foot - Rounding && abs((band.bottom - foot).value) > Rounding.value
        }
        assertEquals(emptyList<Dp>(), inPart)
        assertEquals(tops.last().value, tops.min().value, Rounding.value)
    }

    @Config(qualifiers = "w891dp-h411dp-xxhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun sidewaysWithLargeTextTheMessageStartsAGroupUnderTheTop() {
        show(HomeSample.offline)
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val firstInk = (0 until pixels.height).first { y ->
            (0 until pixels.width).any { x -> pixels[x, y].differs(pixels[0, 0]) }
        }
        assertEquals(Space.Group.value, firstInk / compose.density.density, Rounding.value)
        assertTrue(settings.getUnclippedBoundsInRoot().top >= dockTop - Rounding)
        settings.performScrollTo().assertIsDisplayed()
        assertGapAboveSettings()
    }

    @Config(qualifiers = "w891dp-h411dp-xxhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun sidewaysTheMessageScrollsUnderTheStatusStrip() {
        show(HomeSample.offline)
        compose.statusBar(24.dp)
        val bar = (24 * compose.density.density).roundToInt()
        fun pixels() = compose.onRoot().captureToImage().toPixelMap()
        val paper = pixels()[0, 0]
        val top = compose.onNodeWithText(OFFLINE).getUnclippedBoundsInRoot().top
        assertFalse(pixels().stripShown(bar, paper))
        list.performTouchInput { swipeUp(startY = bottom * 0.6f, endY = bottom * 0.4f, durationMillis = 600) }
        compose.waitForIdle()
        assertTrue(compose.onNodeWithText(OFFLINE).getUnclippedBoundsInRoot().top < top - 24.dp)
        assertTrue(pixels().stripShown(bar, paper))
    }

    private fun assertGapAboveSettings() {
        val retry = compose.onNodeWithText("Retry").getUnclippedBoundsInRoot()
        val gap = settings.getUnclippedBoundsInRoot().top - retry.bottom
        assertTrue("$gap", gap >= 48.dp - Rounding)
    }

    @Test fun editHomeEndsWithItsOwnActions() {
        show(HomeSample.editing)
        list.performScrollToNode(hasText("Add section"))
        repeat(3) { list.performTouchInput { swipeUp() } }
        settings.assertDoesNotExist()
    }

    @Test fun onlyTheLastItemMovesToTheFoot() {
        val positions = IntArray(3)
        with(TopWithLastAtBottom) { Density(1f).arrange(1000, intArrayOf(100, 200, 50), positions) }
        assertArrayEquals(intArrayOf(0, 100, 950), positions)
        with(TopWithLastAtBottom) { Density(1f).arrange(320, intArrayOf(100, 200, 50), positions) }
        assertArrayEquals(intArrayOf(0, 100, 300), positions)
    }

    private fun middle(): Dp = compose.onNodeWithText("Settings", useUnmergedTree = true)
        .getUnclippedBoundsInRoot().let { (it.top + it.bottom) / 2 }

    private companion object {
        val Dock = 180.dp
        val BackBy = 40.dp
        val Rounding = 0.5.dp
        const val OFFLINE = "Can’t reach Music\u00A0Assistant"

        val ShortHomeInPart = 520.dp
        const val PRESS_MS = 400L
    }
}
