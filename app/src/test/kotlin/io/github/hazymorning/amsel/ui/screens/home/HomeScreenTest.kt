package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.sample.HomeSample
import io.github.hazymorning.amsel.sample.SpokenSample
import io.github.hazymorning.amsel.ui.components.LocalDockInset
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HomeScreenTest {
    @get:Rule val compose = createComposeRule()

    private val home = HomeSample.editing.stored()

    private val edits = mutableListOf<HomeLayout>()

    private val editing = mutableListOf<Boolean>()

    private val actions = homeActions(setEditing = { editing += it }, edit = { change -> edits += home.change() })

    private fun show(state: HomeUiState, actions: HomeActions = this.actions) =
        compose.setContent { AmselTheme { TestHome(state, actions) } }

    @Test fun longPressingASectionTitleStartsEditing() {
        show(HomeSample.home)
        compose.onNodeWithText("Smart playlists").performTouchInput { longClick() }
        assertEquals(listOf(true), editing)
    }

    @Test fun talkBackOffersEditHomeOnATitle() {
        show(HomeSample.home)
        compose.onNodeWithText("Smart playlists").performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(listOf(true), editing)
    }

    @Test fun doneLeavesEditMode() {
        show(HomeSample.editing)
        compose.onNodeWithText("Done").performClick()
        assertEquals(listOf(false), editing)
    }

    @Test fun theFirstChipChoosesWhatASectionShows() {
        show(HomeSample.editing)
        compose.onAllNodesWithContentDescription("What to show: Recently played").onFirst().performClick()
        compose.onNodeWithText("Random albums").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(home.setOption("s2", SectionOption.RandomAlbums)), edits)
    }

    @Test fun theSecondChipChoosesHowItShowsThem() {
        show(HomeSample.editing)
        compose.onAllNodesWithContentDescription("Show as: Row").onFirst().performClick()
        compose.onNodeWithText("Big covers").performClick()
        assertEquals(listOf(home.setLayout("s2", SectionLayout.Big)), edits)
    }

    @Test fun cardsAreOfferedOnlyToASectionOfBooksOrEpisodes() {
        val books = SectionUi("s9", SectionOption.NewAudiobooks, SectionLayout.Row, SpokenSample.newBooks)
        val state = mutableStateOf(HomeSample.editing)
        val actions = homeActions(edit = { change -> edits += state.value.stored().change() })
        compose.setContent { AmselTheme { TestHome(state.value, actions) } }
        compose.onAllNodesWithContentDescription("Show as: Row").onFirst().performClick()
        compose.onNodeWithText("Big covers").assertIsDisplayed()
        compose.onNodeWithText("Cards").assertDoesNotExist()
        state.value = HomeSample.editing.copy(sections = listOf(books.copy(offersCards = true)))
        compose.onAllNodesWithContentDescription("Show as: Row").onFirst().performClick()
        compose.onNodeWithText("Cards").performClick()
        assertEquals(listOf(state.value.stored().setLayout("s9", SectionLayout.Cards)), edits)
    }

    @Test fun aCardResumesWhereTheSectionListsWhatIsInProgressAndOpensElsewhere() {
        val opened = mutableListOf<String>()
        val resumed = mutableListOf<String>()
        val inProgress = HomeSample.cards.sections.first()
        val books = SectionUi("s10", SectionOption.NewAudiobooks, SectionLayout.Cards, SpokenSample.newBooks.take(1))
        compose.setContent {
            AmselTheme {
                TestHome(
                    HomeUiState(listOf(inProgress.copy(items = inProgress.items.take(1)), books)),
                    homeActions(open = { item, _ -> opened += item.title }, resume = { resumed += it.title }),
                )
            }
        }
        val resumes = SemanticsMatcher("resumes on a tap") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == "Resume"
        }
        compose.onNodeWithText("Anna Karenina").assert(resumes).performClick()
        compose.onNodeWithText("Crime and Punishment").assert(!resumes).performClick()
        assertEquals(listOf("Anna Karenina"), resumed)
        assertEquals(listOf("Crime and Punishment"), opened)
    }

    @Test fun aCardSaysABookIsFinishedAndAnEpisodePlayed() {
        val book = SpokenSample.newBooks.single { it.fullyPlayed }
        val episode = SpokenSample.continueListening.last().copy(fullyPlayed = true)
        val pins = SectionUi("s10", SectionOption.Pinned, SectionLayout.Cards, listOf(book, episode))
        compose.setContent { AmselTheme { TestHome(HomeUiState(listOf(pins))) } }
        compose.onNodeWithText(book.title).assert(hasText("Finished"))
        compose.onNodeWithText(episode.title).assert(hasText("Played"))
    }

    @Test fun theSectionsMoreRemovesIt() {
        show(HomeSample.editing)
        compose.onAllNodesWithContentDescription("More options for Recently played").onFirst().performClick()
        compose.onNodeWithText("Move up").assertDoesNotExist()
        compose.onNodeWithText("Remove").performClick()
        assertEquals(listOf(home.remove("s2")), edits)
    }

    @Test fun theSectionsMoreHidesItsTitleAndShowsItAgain() {
        show(HomeSample.editing)
        compose.onAllNodesWithContentDescription("More options for Recently played").onFirst().performClick()
        compose.onNodeWithText("Hide title").performClick()
        assertEquals(listOf(home.setTitled("s2", false)), edits)
    }

    @Test fun aSectionShowsItsTitleOnlyWhereItsTitled() {
        val home = HomeSample.home
        val state = mutableStateOf(home)
        compose.setContent { AmselTheme { TestHome(state.value) } }
        compose.onNodeWithText("Recently played").assertIsDisplayed()
        compose.onNodeWithText("Smart playlists").assertIsDisplayed()
        state.value = home.copy(
            sections = home.sections.map { it.copy(titled = it.option != SectionOption.Everything) },
        )
        compose.onNodeWithText("Recently played").assertDoesNotExist()
        compose.onNodeWithText("Smart playlists").assertIsDisplayed()
    }

    @Test fun homesSearchFieldOpensSearch() {
        var asked = 0
        val home = HomeSample.home
        val search = SectionUi("s9", SectionOption.Search, SectionLayout.Row, emptyList(), titled = false)
        compose.setContent {
            AmselTheme {
                TestHome(home.copy(sections = listOf(search) + home.sections), homeActions(search = { asked++ }))
            }
        }
        compose.onNodeWithText("Songs, albums, artists").performClick()
        assertEquals(1, asked)
    }

    @Test fun withEveryTitleHiddenALongPressOnAFreeSpotEditsHome() {
        val home = HomeSample.home
        var more = 0
        compose.setContent {
            AmselTheme {
                TestHome(
                    home.copy(sections = home.sections.map { it.copy(titled = false) }),
                    actions.copy(more = { more++ }),
                )
            }
        }
        compose.onNodeWithText("Recently played").assertDoesNotExist()
        compose.onNodeWithText("Smart playlists").assertDoesNotExist()
        val cover = home.sections.first { it.items.isNotEmpty() }.items.first().title
        compose.onNodeWithText(cover).performTouchInput { longClick() }
        assertEquals(1, more)
        assertEquals(emptyList<Boolean>(), editing)
        compose.onRoot().performTouchInput { longClick(Offset(width * 0.02f, height * 0.5f)) }
        assertEquals(listOf(true), editing)
    }

    @Test fun talkBackMovesASectionFromItsTitle() {
        show(HomeSample.editing)
        compose.onNode(movable("Recently played")).act("Move up")
        compose.onNode(movable("Recently played")).act("Move down")
        assertEquals(listOf(home.move("s2", 0), home.move("s2", 2)), edits)
    }

    @Test fun holdingASectionAndMovingItCarriesItDown() {
        show(HomeSample.editing)
        val title = compose.onNode(movable("Pinned"))
        title.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(0f, 1f))
        }
        repeat(12) {
            title.performTouchInput { moveBy(Offset(0f, 120f)) }
            compose.waitForIdle()
        }
        title.performTouchInput { up() }
        compose.waitForIdle()
        assertTrue("no move in $edits", edits.single().sections.indexOfFirst { it.id == "s1" } > 0)
    }

    @Test fun holdingATitleAndLettingGoNeitherMovesNorRenames() {
        show(HomeSample.editing)
        compose.onNode(movable("Pinned")).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Section name").assertDoesNotExist()
        assertEquals(emptyList<HomeLayout>(), edits)
    }

    @Test fun aTapOnATitleRenamesTheSectionOnce() {
        show(HomeSample.editing)
        compose.onNode(movable("Pinned")).performClick()
        compose.onNodeWithContentDescription("Section name").performTextReplacement("Favourites")
        compose.onNodeWithContentDescription("Section name").performImeAction()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Section name").assertDoesNotExist()
        assertEquals(listOf(home.setTitle("s1", "Favourites")), edits)
    }

    @Test fun holdingAPinAndMovingItPutsItFirst() {
        show(HomeSample.editing)
        compose.onNode(movable("Saltwater")).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveBy(Offset(-width / 10f - 5f, 0f)) }
            up()
        }
        compose.waitForIdle()
        val pins = listOf("album/3", "playlist/1", "radio/1", "artist/2", "album/1", "album/2").map { "library://$it" }
        assertEquals(listOf(home.arrangePins("s1", pins)), edits)
    }

    @Test fun talkBackMovesAPin() {
        show(HomeSample.editing)
        compose.onNode(movable("Saltwater")).act("Move later")
        assertNotEquals(home, edits.single())
    }

    @Test fun sectionsThatFoundNothingLeaveAWayBackToEditing() {
        show(HomeSample.nothingShown)
        compose.onNodeWithText("Add music in Music\u00A0Assistant").assertDoesNotExist()
        compose.onNodeWithText("Edit Home").performClick()
        assertEquals(listOf(true), editing)
    }

    @Test fun anEmptyLibrarySendsToMusicAssistant() {
        var opened = false
        compose.setContent {
            AmselTheme {
                TestHome(HomeSample.empty, homeActions(openWebUi = { opened = true }))
            }
        }
        compose.onNodeWithText("Edit Home").assertDoesNotExist()
        compose.onNodeWithText("Open Music\u00A0Assistant").performClick()
        assertTrue(opened)
    }

    @Test fun anEmptyHomeOffersASection() {
        show(HomeSample.noSections)
        compose.onNodeWithText("Add section").performClick()
        assertEquals(listOf(true), editing)
    }

    @Test fun anEmptyHomeBeingEditedAsksAtOnceWhatItsFirstSectionShows() {
        show(HomeSample.noSections.copy(editing = true))
        compose.onNodeWithText("Recently played songs").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(home.add(SectionOption.RecentSongs)), edits)
    }

    @Test fun addSectionAsksWhatTheNewSectionShows() {
        show(HomeSample.editing)
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Add section"))
        compose.onNodeWithText("Add section").performClick()
        compose.onNodeWithText("Songs you play most").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(home.add(SectionOption.TopSongs)), edits)
    }

    @Test fun editHomeSaysWhatATapAndAHoldOnATitleDo() {
        show(HomeSample.editing)
        compose.onNodeWithText("Tap a heading to rename it. Hold and drag it to move the section.").assertIsDisplayed()
    }

    @Test fun aSectionsActionsRenameIt() {
        show(HomeSample.editing)
        compose.onNodeWithContentDescription("More options for Pinned").performClick()
        compose.onNodeWithText("Rename").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Section name").performTextReplacement("Favourites")
        compose.onNodeWithContentDescription("Section name").performImeAction()
        compose.waitForIdle()
        assertEquals(listOf(home.setTitle("s1", "Favourites")), edits)
    }

    @Test fun addSectionStandsClearOfTheDock() {
        val dock = 180.dp
        val inset = mutableStateOf(dock)
        compose.setContent {
            AmselTheme {
                CompositionLocalProvider(LocalDockInset provides inset) {
                    TestHome(HomeSample.editing)
                }
            }
        }
        val list = compose.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasText("Add section"))
        repeat(3) { list.performTouchInput { swipeUp() } }
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val button = compose.onNodeWithText("Add section").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Add section ends at ${button.bottom}, the dock starts at ${screen.bottom - dock}",
            button.bottom <= screen.bottom - dock,
        )
    }

    private fun SemanticsNodeInteraction.act(label: String) {
        val actions = fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { actions.first { it.label == label }.action() }
    }

    private fun movable(text: String) = hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)
}
