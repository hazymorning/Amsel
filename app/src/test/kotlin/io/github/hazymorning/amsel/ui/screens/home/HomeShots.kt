package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.app.Tip
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.sample.HomeSample
import io.github.hazymorning.amsel.testing.ScreenshotTest
import io.github.hazymorning.amsel.testing.ShotVariant.Dark
import io.github.hazymorning.amsel.testing.ShotVariant.LargeFont
import io.github.hazymorning.amsel.testing.ShotVariant.Light
import io.github.hazymorning.amsel.ui.theme.AmselSheet
import org.junit.Test

class HomeShots : ScreenshotTest() {
    @Test fun grid() = snap("home_grid", listOf(Light, LargeFont)) { TestHome(HomeSample.grid) }

    @Test fun asItComes() = snap("home_as_it_comes") { TestHome(HomeSample.asItComes) }

    // Cards for any section of books or episodes: what is left once begun, "Finished" once done, else the length.
    @Test fun cards() = snap("home_cards", listOf(Light, Dark)) { TestHome(HomeSample.cards) }

    @Test fun cardsNarrowInGerman() = snap("home_cards_narrow_german", listOf(Light, LargeFont), "de-w360dp") {
        TestHome(HomeSample.cards)
    }

    @Test fun untitled() = snap("home_untitled", listOf(Dark)) {
        val search = SectionUi("s9", SectionOption.Search, SectionLayout.Row, emptyList(), titled = false)
        val listening = HomeSample.listening.sections.map { it.copy(titled = false) }
        TestHome(HomeSample.home.copy(sections = listOf(search) + listening + HomeSample.home.sections))
    }

    @Test fun tip() = snap("home_tip") { TestHome(HomeSample.home, tip = Tip.More) }

    @Test fun refreshing() = snap("home_refreshing", listOf(Light, Dark)) {
        TestHome(HomeSample.home.copy(refreshing = true))
    }

    @Test fun editingLongNamesInGerman() = snap("home_edit_narrow_german", listOf(Light, LargeFont), "de-w360dp") {
        TestHome(longNames)
    }

    @Test fun whatSheet() = snapScreen("home_what", listOf(Light, Dark)) {
        OverEditing { TestSectionOptions(SectionOption.Everything) }
    }

    @Test fun whatSheetInGerman() = snapScreen("home_what_narrow_german", listOf(Light, LargeFont), "de-w360dp") {
        OverEditing { TestSectionOptions(SectionOption.TopSongs) }
    }

    // A music service's rows follow Home's own choices, a group for each service.
    @Test fun whatSheetWithRows() = snapScreen("home_what_rows") {
        OverEditing {
            TestSectionOptions(SectionOption.Recommendations, rows = TidalRows, currentRow = TidalRows[1])
        }
    }

    // Cards are offered to a section of books or episodes.
    @Test fun howSheet() = snapScreen("home_how") {
        OverEditing { SectionLayoutSheetContent(SectionLayout.Cards, offersCards = true) {} }
    }

    @Test fun pinSheet() = snapScreen("home_pin", listOf(Light, Dark)) { OverHome { Pin() } }

    // Create waits for a name.
    @Test fun pinToANewSection() =
        snapScreen("home_pin_new", before = { onNodeWithText("New section").performClick() }) { OverHome { Pin() } }

    @Test fun sectionMore() = snapScreen("home_edit_more") {
        OverEditing {
            SectionActionsSheetContent(
                stringResource(PlaybackR.string.recently_played),
                titled = true,
                onTitled = {},
                onRemove = {},
                onRename = {},
            )
        }
    }
}

@Composable
private fun OverHome(sheet: @Composable () -> Unit) {
    TestHome(HomeSample.grid)
    AmselSheet(onDismiss = {}) { sheet() }
}

@Composable
private fun Pin() = PinSheetContent(HomeSample.pinSections, onPick = {}, onCreate = {})

@Composable
private fun OverEditing(sheet: @Composable () -> Unit) {
    TestHome(HomeSample.editing)
    AmselSheet(onDismiss = {}) { sheet() }
}

// As the Tidal provider names its rows for an account.
private val TidalRows = listOf("Custom mixes", "Radio stations for you", "Recommended new tracks", "Popular playlists")
    .map { RecommendationRow("tidal--Hx7kQ2", it.lowercase().replace(' ', '_'), it) }

private val longNames = HomeSample.editing.sections.let { sections ->
    HomeUiState(
        listOf(
            sections[1].copy(
                option = SectionOption.RecentPlaylists,
                layout = SectionLayout.Small,
                title = "Musik für lange Sonntagnachmittage im Garten",
            ),
            sections[2].copy(option = SectionOption.RecentStations, layout = SectionLayout.Big),
            sections[3].copy(option = SectionOption.TopArtists, layout = SectionLayout.Small),
        ),
        editing = true,
    )
}
