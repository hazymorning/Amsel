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
import io.github.hazymorning.amsel.ui.model.SpokenWord
import io.github.hazymorning.amsel.ui.theme.AmselSheet
import org.junit.Test

class HomeShots : ScreenshotTest() {
    // At 200 % the cards drop to one column.
    @Test fun grid() = snap("home_grid", listOf(Light, LargeFont)) { Home(HomeSample.grid) }

    @Test fun asItComes() = snap("home_as_it_comes") { Home(HomeSample.asItComes) }

    // Cards for any section of books or episodes: what is left once begun, "Finished" once done, else the length.
    @Test fun cards() = snap("home_cards", listOf(Light, Dark)) { Home(HomeSample.cards) }

    // Where "Noch 13 Std. 38 Min." has no room, "Noch 14 Std."; at 200 % the cover's larger corners and the card's
    // around them.
    @Test fun cardsNarrowInGerman() = snap("home_cards_narrow_german", listOf(Light, LargeFont), "de-w360dp") {
        Home(HomeSample.cards)
    }

    // Untitled sections are 32 dp apart, not a heading's height; at night the cards take their
    // covers' hue.
    @Test fun untitled() = snap("home_untitled", listOf(Dark)) {
        val search = SectionUi("s9", SectionOption.Search, SectionLayout.Row, emptyList(), titled = false)
        val listening = HomeSample.listening.sections.map { it.copy(titled = false) }
        Home(HomeSample.home.copy(sections = listOf(search) + listening + HomeSample.home.sections))
    }

    @Test fun tip() = snap("home_tip") { Home(HomeSample.home, Tip.More) }

    // While it refreshes, Home stands down and the disc spins in the room it leaves above the first section.
    @Test fun refreshing() = snap("home_refreshing", listOf(Light, Dark)) {
        Home(HomeSample.home.copy(refreshing = true), onRefresh = {})
    }

    // The longest choice fits its chip on one line; at 200 % the title takes a second line, the chip's
    // value wraps and the bar shortens to "Bearbeiten".
    @Test fun editingLongNamesInGerman() = snap("home_edit_narrow_german", listOf(Light, LargeFont), "de-w360dp") {
        Home(longNames)
    }

    @Test fun whatSheet() = snapScreen("home_what", listOf(Light, Dark)) {
        OverEditing { What(SectionOption.Everything) }
    }

    // Groups stand clearly apart, at 200 % too, where a choice takes a second line.
    @Test fun whatSheetInGerman() = snapScreen("home_what_narrow_german", listOf(Light, LargeFont), "de-w360dp") {
        OverEditing { What(SectionOption.TopSongs) }
    }

    // A music service's rows follow Home's own choices, a group for each service.
    @Test fun whatSheetWithRows() = snapScreen("home_what_rows") {
        OverEditing {
            WhatSheetContent(
                SectionOption.Recommendations,
                SpokenWord(books = true, podcasts = true, newEpisodes = true),
                TidalRows,
                TidalRows[1],
            ) {}
        }
    }

    // Cards are offered to a section of books or episodes.
    @Test fun howSheet() = snapScreen("home_how") {
        OverEditing { HowSheetContent(SectionLayout.Cards, offersCards = true) {} }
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
            )
        }
    }
}

@Composable
private fun Home(state: HomeUiState, tip: Tip? = null, onRefresh: (() -> Unit)? = null) = HomeScreen(
    state,
    onOpen = { _, _ -> },
    onMore = {},
    onSeeAll = {},
    onOpenWebUi = {},
    tip = tip,
    onRefresh = onRefresh,
)

@Composable
private fun OverHome(sheet: @Composable () -> Unit) {
    Home(HomeSample.grid)
    AmselSheet(onDismiss = {}) { sheet() }
}

@Composable
private fun Pin() = PinSheetContent(HomeSample.pinSections, onPick = {}, onCreate = {})

@Composable
private fun OverEditing(sheet: @Composable () -> Unit) {
    Home(HomeSample.editing)
    AmselSheet(onDismiss = {}) { sheet() }
}

// Books and podcasts too, so every choice is listed.
@Composable
private fun What(current: SectionOption) =
    WhatSheetContent(current, SpokenWord(books = true, podcasts = true, newEpisodes = true)) {}

// As the Tidal provider names its rows for an account.
private val TidalRows = listOf("Custom mixes", "Radio stations for you", "Recommended new tracks", "Popular playlists")
    .map { RecommendationRow("tidal--Hx7kQ2", it.lowercase().replace(' ', '_'), it) }

// A long custom name, and the longest choices and layouts.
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
