package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.model.SpokenWord
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.Space
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home's edit sheets in a box shorter than their lists, so they scroll. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HomeEditSheetsTest {
    @get:Rule val compose = createComposeRule()

    // The space a choice row keeps under its glyphs; the sheet's bottom is measured from them.
    private var under = 0.dp

    private fun show(current: SectionOption) = compose.setContent {
        AmselTheme {
            under = rowGlyphBottom(RowLead.None, twoLines = false)
            Box(Modifier.height(SHEET)) {
                WhatSheetContent(current, SpokenWord(books = true, podcasts = true, newEpisodes = true)) {}
            }
        }
    }

    @Test fun theSheetOpensWithItsChosenRowInTheMiddleOfTheList() {
        show(SectionOption.FavoriteAlbums)
        val row = compose.onNodeWithText("Favourite albums").assertIsDisplayed().getUnclippedBoundsInRoot()
        val list = compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        assertEquals(((list.top + list.bottom) / 2).value, ((row.top + row.bottom) / 2).value, 1f)
    }

    @Test fun theLastChoiceOpensWholeAboveTheSheetsFoot() {
        show(SectionOption.YourPodcasts)
        val row = compose.onNodeWithText("Your podcasts").assertIsDisplayed().getUnclippedBoundsInRoot()
        // Its glyphs end Space.SheetEdge above the bottom, as the title's capitals start that far below the top.
        assertEquals((SHEET - Space.SheetEdge).value, (row.bottom - under).value, 1f)
    }

    @Test fun aChoiceNearTheTopLeavesTheSheetAtItsTitle() {
        show(SectionOption.Everything)
        compose.onNodeWithText("What to show").assertIsDisplayed()
    }

    @Test fun everyLineUnderTheFieldIsAChoiceOrTheNameOfItsGroup() {
        show(SectionOption.Everything)
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertCountEquals(SectionOption.entries.size - 1)
        compose.onAllNodes(isHeading()).assertCountEquals(1 + WhatGroup.entries.size)
        compose.onNodeWithText("New albums").assertExists()
    }

    @Test fun typingKeepsTheChoicesThatHoldEveryWord() {
        show(SectionOption.Everything)
        compose.onNode(hasSetTextAction()).performTextInput("song")
        compose.onNodeWithText("Recently played songs").assertIsDisplayed()
        compose.onNodeWithText("New albums").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("zzz")
        compose.onNodeWithText("Nothing found for “zzz”", substring = true).assertExists()
    }

    @Test fun theMusicServicesRowsFollowAndTheChosenStaysWhenNoLongerOffered() {
        val mixes = RecommendationRow("tidal--Hx7kQ2", "custom_mixes", "Custom mixes")
        val flow = RecommendationRow("deezer--Lp3", "flow", "Flow")
        compose.setContent {
            AmselTheme {
                Box(Modifier.height(SHEET)) {
                    WhatSheetContent(SectionOption.Recommendations, SpokenWord(), listOf(mixes), flow) {}
                }
            }
        }
        compose.onNodeWithText("Flow").assertIsSelected().assertIsDisplayed()
        compose.onNodeWithText("Custom mixes").assertIsNotSelected()
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertCountEquals(WhatGroup.entries.flatMap { it.options }.count { it.isOffered(SpokenWord()) } + 2)
    }

    // As short as the How sheet gets held sideways at a large type size: it scrolls to its last layout.
    @Test fun theHowSheetScrollsToItsLastChoice() {
        compose.setContent {
            AmselTheme {
                under = rowGlyphBottom(RowLead.None, twoLines = false)
                Box(Modifier.height(SHORT)) { HowSheetContent(SectionLayout.Grid, offersCards = true) {} }
            }
        }
        compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        val row = compose.onNodeWithText("List").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals((SHORT - Space.SheetEdge).value, (row.bottom - under).value, 1f)
    }
}

private val SHEET = 480.dp

private val SHORT = 240.dp
