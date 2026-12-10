package io.github.hazymorning.amsel.ui.screens.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import io.github.hazymorning.amsel.data.home.HomeItem
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.HomeSection
import io.github.hazymorning.amsel.data.home.SectionItems
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.sample.HomeSample
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class PinSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun uri(n: Int) = "library://album/$n"

    private fun section(id: String, vararg pins: Int, title: String? = null) =
        HomeSection(id, SectionOption.Pinned, SectionLayout.Grid, title, pins = pins.map(::uri))

    // Album 5 has no cover.
    private fun sections(vararg sections: HomeSection, loaded: List<Int> = (1..6).toList()) = pinSections(
        HomeLayout(sections.toList() + HomeSection("n", SectionOption.NewAlbums, SectionLayout.Row)),
        mapOf(SectionOption.Pinned to SectionItems(loaded.map { HomeItem(uri(it), "album", "Album $it") })),
    ) { MediaUi(it.uri, MediaKind.Album, it.name, art = ArtRef(it.name).takeUnless { _ -> it.name == "Album 5" }) }

    @Test fun eachSectionOfPinsIsOfferedInHomesOrder() {
        val offered = sections(section("b", 1, title = "Books"), section("a", 2))
        assertEquals(listOf("b", "a"), offered.map { it.id })
        assertEquals(listOf("Books", null), offered.map { it.title })
    }

    @Test fun fourCoversShowTwoByTwo() {
        val shown = sections(section("a", 4, 3, 2, 1, 6)).single()
        assertEquals(listOf("Album 4", "Album 3", "Album 2", "Album 1"), shown.names)
        assertEquals("Album 4", shown.art?.base)
        assertEquals(listOf("Album 4", "Album 3", "Album 2", "Album 1"), shown.art?.quarters?.map { it.base })
    }

    @Test fun withFewerCoversTheFirstShowsAlone() {
        val shown = sections(section("a", 5, 2, 3, 1)).single()
        assertEquals("Album 2", shown.art?.base)
        assertEquals(emptyList<ArtRef>(), shown.art?.quarters)
    }

    @Test fun aPinNotLoadedIsLeftOut() {
        val shown = sections(section("a", 2, 7, 1), loaded = listOf(1, 2)).single()
        assertEquals(listOf("Album 2", "Album 1"), shown.names)
    }

    @Test fun aSectionWhosePinsAreNotLoadedIsNotCalledEmpty() {
        val shown = sections(section("a", 7), section("b"), loaded = emptyList())
        assertEquals(listOf(false, true), shown.map { it.empty })
    }

    @Test fun anEmptySectionShowsThePin() {
        val shown = sections(section("a")).single()
        assertEquals(emptyList<String>(), shown.names)
        assertNull(shown.art)
    }

    private var picked: String? = null
    private var created: String? = null

    private fun show() = compose.setContent {
        AmselTheme {
            PinSheetContent(HomeSample.pinSections, onPick = { picked = it }, onCreate = { created = it })
        }
    }

    @Test fun aSectionWithoutATitleIsCalledPinned() {
        show()
        compose.onNodeWithText("Pinned").performClick()
        assertEquals("s1", picked)
    }

    @Test fun anEmptySectionSaysSo() {
        show()
        compose.onNodeWithText("Nothing pinned yet").performClick()
        assertEquals("s10", picked)
    }

    private val name get() = compose.onNode(hasSetTextAction())

    @Test fun aNewSectionWaitsForItsName() {
        show()
        compose.onNodeWithText("New section").performClick()
        compose.onNodeWithText("Create").assertIsNotEnabled()
        name.performTextReplacement("   ")
        name.performImeAction()
        assertNull(created)
        compose.onNodeWithText("Create").assertIsNotEnabled()
        name.performTextReplacement("Road trips")
        compose.onNodeWithText("Create").assertIsEnabled().performClick()
        assertEquals("Road trips", created)
        assertNull(picked)
    }

    @Test fun doneOnTheKeyboardCreatesItToo() {
        show()
        compose.onNodeWithText("New section").performClick()
        name.performTextReplacement("Road trips")
        name.performImeAction()
        assertEquals("Road trips", created)
    }

    @Test fun backLeadsFromTheNameToTheSections() {
        show()
        compose.onNodeWithText("New section").performClick()
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Books").performClick()
        assertEquals("s9", picked)
        assertNull(created)
    }
}
