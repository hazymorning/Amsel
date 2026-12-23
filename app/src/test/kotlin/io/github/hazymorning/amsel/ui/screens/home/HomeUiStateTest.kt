package io.github.hazymorning.amsel.ui.screens.home

import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.data.home.SectionSource
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeUiStateTest {
    private fun album(n: Int) = MediaUi("library://album/$n", MediaKind.Album, "Album $n")

    private fun section(id: String, items: List<MediaUi> = emptyList(), loading: Boolean = false) =
        SectionUi(id, SectionOption.NewAlbums, SectionLayout.Row, items, loading = loading)

    @Test fun onlySectionsWithSomethingShowOutsideEditMode() {
        val state = HomeUiState(listOf(section("a", listOf(album(1))), section("b"), section("c", loading = true)))
        assertEquals(listOf("a", "c"), state.visible.map { it.id })
        assertEquals(listOf("a", "b", "c"), state.copy(editing = true).visible.map { it.id })
    }

    @Test fun loadingMeansEverySectionOnScreenStillLoads() {
        assertTrue(HomeUiState(listOf(section("a", loading = true), section("b"))).loading)
        assertFalse(HomeUiState(listOf(section("a", loading = true), section("b", listOf(album(1))))).loading)
        assertFalse(HomeUiState().loading)
    }

    @Test fun anEmptyLibraryHasNoContent() {
        assertFalse(HomeUiState().hasContent)
        assertFalse(HomeUiState(listOf(section("a", loading = true))).hasContent)
        assertTrue(HomeUiState(listOf(section("a"), section("b", listOf(album(1))))).hasContent)
    }

    @Test fun theSentenceGivesEachChipTheWordBeforeIt() {
        assertEquals(Sentence("Show", "as"), Sentence.of("Show %1\$s as %2\$s"))
        assertEquals(Sentence("Zeigt", "als"), Sentence.of("Zeigt %1\$s als %2\$s"))
        assertEquals(Sentence("", "als"), Sentence.of("%1\$s als %2\$s"))
    }

    @Test fun aSentenceWithoutBothChipsStillShowsItsWords() {
        assertEquals(Sentence("", "Show"), Sentence.of("Show"))
        assertEquals(Sentence("", "%2\$s then %1\$s"), Sentence.of("%2\$s then %1\$s"))
    }

    @Test fun aChoiceIsNamedDifferentlyOnlyWhereItsTitleDoesNotSayItsKind() {
        // Played here's title is Recently played's; Home adds the speaker's name after it. Search is named a field
        // there, under the sheet's own search field.
        assertEquals(
            listOf(SectionOption.PlayedHere, SectionOption.NewAlbums, SectionOption.AllStations, SectionOption.Search),
            SectionOption.entries.filter { it.choice != it.title },
        )
    }

    // A music service's row is listed by its own name, after these.
    @Test fun everyOptionButTheRowsStandsOnceInTheWhatSheet() {
        val listed = OptionGroup.entries.flatMap { it.options }
        val options = SectionOption.entries - SectionOption.Recommendations
        assertEquals(options.toSet(), listed.toSet())
        assertEquals(options.size, listed.size)
    }

    @Test fun theWhatSheetsSearchMatchesEveryWordInAChoiceOrItsGroupWhateverTheAccents() {
        val recent = OptionChoice("Recently played", SectionOption.RecentSongs, chosen = false)
        val books = OptionChoice("Neue Hörbücher", SectionOption.NewAudiobooks, chosen = false)
        val groups = listOf(OptionChoices("Songs", listOf(recent)), OptionChoices("Hörbücher", listOf(books)))
        fun found(query: String) = groups.matching(query).flatMap { group -> group.choices.map { it.option } }
        assertEquals(listOf(SectionOption.RecentSongs), found("songs RECENT"))
        assertEquals(listOf(SectionOption.NewAudiobooks), found(" horbu "))
        assertEquals(emptyList<SectionOption>(), found("songs neue"))
        assertEquals(groups, groups.matching("  "))
    }

    @Test fun aGroupOfTheWhatSheetHoldsOneKindOrTheSpokenWord() {
        val spoken = setOf(SectionSource.Audiobooks, SectionSource.Podcasts)
        OptionGroup.entries.drop(1).forEach { group ->
            val sources = group.options.map { it.source }.toSet()
            assertTrue("$group mixes $sources", sources.size == 1 || sources == spoken)
        }
    }
}
