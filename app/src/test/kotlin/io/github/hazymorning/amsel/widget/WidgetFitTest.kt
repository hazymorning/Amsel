package io.github.hazymorning.amsel.widget

import io.github.hazymorning.amsel.widget.WidgetSizes.PADDING
import io.github.hazymorning.amsel.widget.widgetFit as fit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFitTest {
    private fun widgetFit(
        width: Float,
        height: Float,
        buttons: Int,
        type: WidgetLineHeights = WidgetLineHeights(),
        time: Boolean = false,
        words: Boolean = true,
        bare: Boolean = false,
        cover: Boolean = true,
        keepsButtons: Boolean = false,
        resting: Boolean = false,
    ) = fit(width, height, buttons, type, time, words, bare, cover, keepsButtons, resting)

    @Test fun eachSizeHasItsForm() {
        assertEquals(WidgetForm.Tile, widgetFit(80f, 96f, 3).form)
        assertEquals(WidgetForm.Pad, widgetFit(172f, 96f, 3, keepsButtons = true).form)
        assertEquals(WidgetForm.Bar, widgetFit(172f, 96f, 3).form)
        assertEquals(WidgetForm.Line, widgetFit(172f, 96f, 0, cover = false).form)
        assertEquals(WidgetForm.Card, widgetFit(172f, 204f, 3).form)
        assertEquals(WidgetForm.Bar, widgetFit(356f, 96f, 3).form)
        assertEquals(WidgetForm.Player, widgetFit(356f, 204f, 3).form)
    }

    @Test fun twoCellsHoldThreeButtons() {
        assertEquals(3, widgetFit(172f, 96f, 4, keepsButtons = true).buttons)
        assertEquals(3, widgetFit(172f, 204f, 4).buttons)
        assertEquals(2, widgetFit(150f, 96f, 4, keepsButtons = true).buttons)
    }

    /** Two cells by one: Now Playing shows what plays, as the buttons widgets are there for the buttons. */
    @Test fun aNarrowRowKeepsWhatPlaysAndDropsTheButtons() {
        val fit = widgetFit(162f, 65f, 3)
        assertEquals(WidgetForm.Bar, fit.form)
        assertEquals(0, fit.buttons)
        assertEquals(65f - 2 * PADDING, fit.art, 0.01f)
        assertEquals(1, fit.words.titleLines)
        assertEquals(0f, widgetFit(120f, 65f, 3).art, 0.01f)
        assertEquals(WidgetForm.Pad, widgetFit(162f, 65f, 3, keepsButtons = true).form)
        assertEquals(0, widgetFit(260f, 65f, 3).buttons)
        assertEquals(3, widgetFit(356f, 65f, 3).buttons)
        // At rest the buttons start something, and nothing plays to show.
        assertEquals(WidgetForm.Pad, widgetFit(162f, 65f, 3, cover = false, resting = true).form)
    }

    @Test fun withoutRoomForACoverTheWordsTakeTheWidth() {
        assertEquals(WidgetForm.Line, widgetFit(162f, 65f, 3, cover = false).form)
        val bar = widgetFit(356f, 96f, 3, cover = false)
        assertEquals(WidgetForm.Bar to 0f, bar.form to bar.art)
        assertEquals(3, bar.buttons)
        assertEquals(WidgetForm.Card, widgetFit(356f, 204f, 5, cover = false).form)
        assertEquals(WidgetForm.Card, widgetFit(260f, 162f, 4, cover = false).form)
    }

    @Test fun aThreeByTwoWidgetShowsItsCoverBesideTheWords() {
        val fit = widgetFit(260f, 162f, 4)
        assertEquals(WidgetForm.Player, fit.form)
        assertEquals(4, fit.buttons)
        assertEquals(162f - 2 * PADDING - WidgetSizes.CELL_HEIGHT - WidgetSizes.WORDS_TO_CELLS, fit.art, 0.01f)
        assertEquals(WidgetWords(speaker = true, titleLines = 1, subtitle = true), fit.words)
        assertEquals(WidgetForm.Card, widgetFit(162f, 162f, 3).form)
    }

    @Test fun noTargetIsNarrowerThanATouchTarget() {
        for (width in 110..420 step 2) {
            val fit = widgetFit(width.toFloat(), 96f, 4, keepsButtons = true)
            if (fit.buttons == 0) continue
            val target = (width - 2 * PADDING + WidgetSizes.GAP) / fit.buttons
            assertTrue("$width: $target", target >= WidgetSizes.CELL_MIN - 0.01f)
        }
    }

    @Test fun aTileTakesOneButtonAlone() {
        assertEquals(1, widgetFit(80f, 96f, 3).buttons)
        assertEquals(0, widgetFit(80f, 96f, 0).buttons)
    }

    @Test fun aRowWithoutButtonsShowsWhatPlays() {
        assertEquals(WidgetWords(speaker = true, titleLines = 1, subtitle = false), widgetFit(172f, 96f, 0).words)
    }

    @Test fun noButtonsLeavesTheWordsTheirRoom() {
        assertEquals(WidgetWords(speaker = true, titleLines = 3, subtitle = true), widgetFit(172f, 204f, 0).words)
    }

    @Test fun theTitleTakesTwoLinesWhereTheHeightAllows() {
        assertEquals(1, widgetFit(172f, 150f, 3).words.titleLines)
        assertEquals(2, widgetFit(172f, 204f, 3).words.titleLines)
    }

    @Test fun largeTypeGivesWayInOrder() {
        val large = WidgetLineHeights(speaker = 28f, title = 34f, subtitle = 28f)
        assertEquals(
            WidgetWords(speaker = true, titleLines = 1, subtitle = true),
            widgetFit(172f, 204f, 3, large).words,
        )
        assertEquals(
            WidgetWords(speaker = false, titleLines = 1, subtitle = false),
            widgetFit(172f, 140f, 3, large).words,
        )
    }

    @Test fun aPlayersCoverFillsTheRoomBesideTheWords() {
        val fit = widgetFit(356f, 204f, 3)
        assertEquals(204f - 2 * PADDING - WidgetSizes.CELL_HEIGHT - WidgetSizes.WORDS_TO_CELLS, fit.art, 0.01f)
        assertEquals((356f - 2 * PADDING) / 2, widgetFit(356f, 400f, 3).art, 0.01f)
    }

    @Test fun aBarsCoverIsAsHighAsItsFrame() {
        val fit = widgetFit(356f, 96f, 3)
        assertEquals(96f - 2 * PADDING, fit.art, 0.01f)
        assertEquals(3, fit.buttons)
    }

    @Test fun theTimeGivesWayFirst() {
        val roomy = widgetFit(172f, 204f, buttons = 3, time = true).words
        assertEquals(WidgetWords(speaker = true, titleLines = 2, subtitle = true, time = true), roomy)
        val tight = widgetFit(172f, 184f, buttons = 3, time = true).words
        assertEquals(WidgetWords(speaker = true, titleLines = 2, subtitle = true), tight)
    }

    @Test fun wordsGrowWhereEveryLineHasRoom() {
        assertEquals(WordSize.Regular, widgetFit(172f, 204f, buttons = 3, time = true).size)
        assertEquals(WordSize.Large, widgetFit(172f, 260f, buttons = 3, time = true).size)
        assertEquals(WordSize.Regular, widgetFit(356f, 204f, buttons = 5, time = true).size)
        assertEquals(WordSize.Large, widgetFit(356f, 320f, buttons = 5, time = true).size)
    }

    @Test fun aStripKeepsTwoLinesInSmallerType() {
        val speakerAndTitle = WidgetWords(speaker = true, titleLines = 1, subtitle = false)
        assertEquals(speakerAndTitle to WordSize.Regular, widgetFit(356f, 96f, 3).let { it.words to it.size })
        assertEquals(speakerAndTitle to WordSize.Small, widgetFit(356f, 76f, 3).let { it.words to it.size })
        assertEquals(speakerAndTitle to WordSize.Small, widgetFit(356f, 66f, 3).let { it.words to it.size })
        assertEquals(speakerAndTitle to WordSize.Small, widgetFit(356f, 62f, 3).let { it.words to it.size })
        assertEquals(WidgetWords(speaker = false, titleLines = 1, subtitle = false), widgetFit(356f, 58f, 3).words)
    }

    @Test fun bareButtonsFitMore() {
        assertEquals(2, widgetFit(156f, 156f, buttons = 3).buttons)
        assertEquals(3, widgetFit(156f, 156f, buttons = 3, bare = true).buttons)
        assertEquals(3, widgetFit(156f, 96f, buttons = 4, bare = true, keepsButtons = true).buttons)
    }

    @Test fun withoutWhatPlaysTheButtonsMakeAPad() {
        val four = widgetFit(172f, 204f, buttons = 4, words = false)
        assertEquals(WidgetForm.Pad, four.form)
        assertEquals(4, four.buttons)
        assertEquals(2, four.columns)
        assertEquals((172f - 2 * PADDING + WidgetSizes.GAP) / 2 - WidgetSizes.GAP, four.cell, 0.01f)
        val three = widgetFit(172f, 204f, buttons = 3, words = false)
        assertEquals(3, three.columns)
        assertEquals(WidgetSizes.CELL_HEIGHT, three.cell, 0.01f)
        val five = widgetFit(172f, 204f, buttons = 5, words = false)
        assertEquals(5, five.buttons)
        assertEquals(3, five.columns)
        assertEquals(8, widgetFit(356f, 204f, buttons = 8, words = false).buttons)
    }

    @Test fun aTallNarrowWidgetShowsItsCoverAcross() {
        val fit = widgetFit(172f, 312f, buttons = 3, time = true)
        assertEquals(WidgetForm.Poster, fit.form)
        assertEquals(140f, fit.art, 0.01f)
        assertEquals(3, fit.buttons)
        assertTrue(fit.words.speaker && fit.words.titleLines >= 1)
        assertEquals(WidgetForm.Card, widgetFit(172f, 260f, buttons = 3).form)
    }

    @Test fun aWideWidgetHoldsMoreThanFourButtons() {
        assertEquals(5, widgetFit(356f, 204f, buttons = 5).buttons)
        assertEquals(6, widgetFit(356f, 204f, buttons = 8).buttons)
        assertEquals(8, widgetFit(500f, 204f, buttons = 8).buttons)
    }

    @Test fun aTallWidgetTakesMoreRowsOfButtons() {
        val tall = widgetFit(172f, 312f, 5)
        assertEquals(WidgetForm.Card, tall.form)
        assertEquals(5, tall.buttons)
        assertEquals(3, tall.columns)
        assertEquals(2, buttonRows(tall))
        assertEquals(3, widgetFit(172f, 204f, 5).buttons)
        val player = widgetFit(356f, 312f, 8)
        assertEquals(8, player.buttons)
        assertEquals(4, player.columns)
        assertEquals(6, widgetFit(356f, 204f, 8).buttons)
        assertEquals(WidgetForm.Poster, widgetFit(172f, 312f, 3).form)
    }

    @Test fun playStaysAndTheOthersGiveWayFromTheStart() {
        val set = DefaultSlots.map { it.button }
        fun kept(room: Int, buttons: List<WidgetButton> = set) = standing(buttons, room) { it }
        assertEquals(set, kept(5))
        assertEquals(listOf(WidgetButton.Speakers, WidgetButton.PlayPause, WidgetButton.Next), kept(3))
        assertEquals(listOf(WidgetButton.PlayPause, WidgetButton.Next), kept(2))
        assertEquals(listOf(WidgetButton.PlayPause), kept(1))
        assertEquals(emptyList<WidgetButton>(), kept(0))
        val noPlay = listOf(WidgetButton.Quieter, WidgetButton.Louder, WidgetButton.Speakers)
        assertEquals(listOf(WidgetButton.Louder, WidgetButton.Speakers), kept(2, noPlay))
        val playFirst = listOf(WidgetButton.PlayPause, WidgetButton.Previous, WidgetButton.Next)
        assertEquals(listOf(WidgetButton.PlayPause, WidgetButton.Next), kept(2, playFirst))
    }
}
