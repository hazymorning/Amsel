package io.github.hazymorning.amsel.ui.screens.search

import androidx.compose.runtime.Composable
import io.github.hazymorning.amsel.sample.SearchSampleData
import io.github.hazymorning.amsel.testing.ScreenshotTest
import io.github.hazymorning.amsel.testing.ShotVariant
import io.github.hazymorning.amsel.ui.model.FoundItem
import org.junit.Test

class SearchShots : ScreenshotTest() {
    private val results = SearchResultsUi(
        query = SearchSampleData.QUERY,
        top = FoundItem.Other(SearchSampleData.topAlbum),
        songs = SearchSampleData.songs,
        items = SearchSampleData.albums + SearchSampleData.artists + SearchSampleData.playlists +
            SearchSampleData.radio,
    )

    private val found = SearchUiState(query = SearchSampleData.QUERY, results = results)

    @Test fun results() = snap("search_results", listOf(ShotVariant.Light, ShotVariant.LargeFont)) { Search(found) }

    @Test fun nothingFound() = snap("search_nothing") {
        Search(SearchUiState(query = "zzz", results = SearchResultsUi(query = "zzz")))
    }

    @Composable
    private fun Search(state: SearchUiState) = SearchScreen(state, {}, {}, {}, {}, {}, {})
}
