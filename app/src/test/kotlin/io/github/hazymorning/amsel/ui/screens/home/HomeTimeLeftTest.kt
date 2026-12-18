package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.sample.SpokenSample
import io.github.hazymorning.amsel.testing.sameAs
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What is left of a book begun, in German, on a shelf or in a list of what is in progress. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
class HomeTimeLeftTest {
    @get:Rule val compose = createComposeRule()

    private val book = SpokenSample.book(3, "Moby-Dick", "Herman Melville", progress = 0.02f, remainingSec = LEFT)

    @Test fun theTimeLeftFollowsTheAuthorThenIsRoundedThenStandsAlone() {
        var lines = emptyList<List<String>>()
        compose.setContent {
            lines = listOf(
                book.secondLines(timeLeft = true),
                book.copy(subtitle = null).secondLines(timeLeft = true),
                book.copy(remainingSec = 45 * MINUTE).secondLines(timeLeft = true),
                book.secondLines(timeLeft = false),
            )
        }
        assertEquals(listOf(WHOLE, "Herman Melville · Noch 24\u00A0Std.", ALONE, ROUNDED), lines[0])
        assertEquals(listOf(ALONE, ROUNDED), lines[1])
        assertEquals(listOf("Herman Melville · Noch 45\u00A0Min.", "Noch 45\u00A0Min."), lines[2])
        assertEquals(listOf("Herman Melville"), lines[3])
    }

    @Test fun aRowWithRoomShowsTheWholeLine() = assertShows(SectionLayout.List, WHOLE)

    @Test fun aTileWithNoRoomForTheAuthorShowsTheTimeAlone() = assertShows(SectionLayout.Row, ALONE)

    @Test fun aSmallTileShowsTheTimeRoundedToTheHour() = assertShows(SectionLayout.Small, ROUNDED)

    @Config(fontScale = 2f)
    @Test
    fun atLargeTextARowShowsTheTimeAlone() = assertShows(SectionLayout.List, ALONE)

    @Test fun aRowOfABookWithNoAuthorShowsTheTimeLeft() =
        assertShows(SectionLayout.List, ALONE, book.copy(subtitle = null), whole = ALONE)

    /**
     * [begun], in progress, shows as it would with [line] for its author, while TalkBack reads [whole]. Both are
     * drawn in one place: a list's last row reaches below it, and a cover's round edge is smoothed by its position.
     */
    private fun assertShows(layout: SectionLayout, line: String, begun: MediaUi = book, whole: String = WHOLE) {
        var plain by mutableStateOf(false)
        compose.setContent {
            AmselTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    val section = if (plain) {
                        SectionUi("plain", SectionOption.NewAudiobooks, layout, listOf(begun.copy(subtitle = line)))
                    } else {
                        SectionUi("begun", SectionOption.ContinueListening, layout, listOf(begun))
                    }
                    SectionContent(section, onOpen = {}, onMore = {})
                }
            }
        }
        val item = compose.onNode(hasClickAction())
        item.assert(hasText(whole))
        val shown = item.captureToImage().toPixelMap()
        plain = true
        item.assert(hasText(line))
        assertTrue(shown.sameAs(item.captureToImage().toPixelMap()))
    }

    private companion object {
        const val MINUTE = 60
        const val LEFT = 24 * 60 * MINUTE + 23 * MINUTE
        const val WHOLE = "Herman Melville · Noch 24\u00A0Std. 23\u00A0Min."
        const val ALONE = "Noch 24\u00A0Std. 23\u00A0Min."
        const val ROUNDED = "Noch 24\u00A0Std."
    }
}
