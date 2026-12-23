package io.github.hazymorning.amsel.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetViewsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun drawn(
        content: WidgetContent,
        slots: List<WidgetSlot> = DefaultSlots,
        size: SizeF = WidgetSample.card,
        setup: WidgetSetup = WidgetSetup(slots = slots),
        kind: WidgetKind = WidgetKind.NowPlaying,
    ): View = WidgetSample.plain(context, setup, content, size, kind).apply(context, FrameLayout(context))

    private fun View.button(n: Int): CharSequence? = cells()[n - 1].contentDescription

    private fun View.said(id: Int): CharSequence? = findViewById<View>(id).contentDescription

    private fun View.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun View.shows(id: Int): Boolean = findViewById<View>(id)?.visibility == View.VISIBLE

    private fun View.measured(size: SizeF) {
        val px = { dp: Float -> (dp * resources.displayMetrics.density).toInt() }
        measure(
            View.MeasureSpec.makeMeasureSpec(px(size.width), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(px(size.height), View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    @Test fun eachButtonSaysWhatItDoes() {
        val widget = drawn(WidgetSample.music)
        assertEquals("Speakers", widget.button(1))
        assertEquals("Pause", widget.button(2))
        assertEquals("Next", widget.button(3))
    }

    @Test fun aBooksSkipsAreSeconds() {
        val transport = listOf(WidgetButton.Previous, WidgetButton.PlayPause, WidgetButton.Next).map(::WidgetSlot)
        val widget = drawn(WidgetSample.book.copy(playing = true), transport)
        assertEquals("Back 15 seconds", widget.button(1))
        assertEquals("Forward 30 seconds", widget.button(3))
    }

    @Test fun playAndTheEndStayWhereFewFit() {
        val shown = { size: SizeF -> drawn(WidgetSample.music, size = size).cells().map { it.contentDescription } }
        assertEquals(listOf("Speakers", "Pause", "Next"), shown(WidgetSample.card))
        assertEquals(listOf("Pause", "Next"), shown(SizeF(162f, 204f)))
        assertEquals(listOf("Shuffle, off", "Favourite, on", "Speakers", "Pause", "Next"), shown(WidgetSample.player))
        assertEquals("Pause", drawn(WidgetSample.music, size = WidgetSample.tile).contentDescription)
    }

    @Test fun aNarrowRowShowsWhatPlaysWithoutButtons() {
        val narrow = SizeF(162f, 65f)
        val widget = drawn(WidgetSample.music, size = narrow)
        assertEquals(emptyList<View>(), widget.cells())
        assertEquals(WidgetSample.music.title, widget.text(R.id.widget_title))
        assertEquals(true, widget.shows(R.id.widget_art_box))
        val buttons = drawn(WidgetSample.music, size = narrow, kind = WidgetKind.Buttons)
        assertEquals(listOf("Pause", "Next"), buttons.cells().map { it.contentDescription })
    }

    private val blue = CoverScheme(hue = -1.6, chroma = 0.12)

    private fun picture(side: Int = 64) = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)

    private fun built(
        style: WidgetStyle,
        pictures: WidgetBitmaps,
        size: SizeF,
        content: WidgetContent = WidgetSample.music,
        setup: WidgetSetup = WidgetSetup(style = style),
    ): View {
        val views = WidgetViews(context)
        val fit = views.fit(size.width, size.height, WidgetKind.NowPlaying, setup, content)
        return views.build(1, setup, content, listOf(fit), pictures, clearInk = false, taps = false)
            .apply(context, FrameLayout(context))
    }

    @Test fun aFadeWidgetLiesOnItsCoverUnderItsColour() {
        val pictures = WidgetBitmaps(scheme = blue, backdrop = picture())
        val widget = built(WidgetStyle.Fade, pictures, WidgetSample.player)
        assertEquals(true, widget.shows(R.id.widget_backdrop_cover))
        assertEquals(true, widget.shows(R.id.widget_backdrop_cover_night))
        assertEquals(true, widget.shows(R.id.widget_backdrop_scrim))
        val tint = { id: Int -> widget.findViewById<ImageView>(id).imageTintList?.defaultColor }
        assertEquals(blue.accent(90.0), tint(R.id.widget_backdrop_scrim))
        assertEquals(WidgetFade.lift(blue.accent(90.0)), tint(R.id.widget_backdrop_cover))
        assertEquals(Color.TRANSPARENT, tint(R.id.widget_backdrop_cover_night))
        assertEquals(false, widget.shows(R.id.widget_art_box))
        assertEquals(5, widget.cells().size)
        val next = widget.cells().first { it.contentDescription == "Next" }.findViewById<View>(R.id.widget_cell_shape)
        assertEquals(0, next.backgroundTintList?.defaultColor?.let(Color::alpha))
        assertEquals(
            false,
            built(WidgetStyle.Fade, pictures, WidgetSample.player, WidgetSample.idle).shows(R.id.widget_backdrop_cover),
        )
    }

    @Test fun aFadeWidgetsColourComesFromItsWords() {
        val pictures = WidgetBitmaps(scheme = blue, backdrop = picture())
        val setup = WidgetSetup(style = WidgetStyle.Fade, words = WidgetWordsPosition.After)
        val widget = built(WidgetStyle.Fade, pictures, WidgetSample.player, setup = setup)
        val mask = (widget.findViewById<ImageView>(R.id.widget_backdrop_scrim).drawable as BitmapDrawable).bitmap
        assertEquals(true, Color.alpha(mask.getPixel(0, mask.height - 1)) > Color.alpha(mask.getPixel(0, 0)))
    }

    @Test fun aGlowWidgetShowsItsCoverOnItsGlow() {
        val size = WidgetSample.player
        val views = WidgetViews(context)
        val fit = views.fit(
            size.width,
            size.height,
            WidgetKind.NowPlaying,
            WidgetSetup(style = WidgetStyle.Glow),
            WidgetSample.music,
        )
        val side = views.px(fit.art)
        val glow = DayNightBitmap(picture(), picture())
        val pictures = WidgetBitmaps(scheme = blue, glow = glow, art = mapOf(side to picture(side)))
        val widget = built(WidgetStyle.Glow, pictures, size)
        assertEquals(true, widget.shows(R.id.widget_backdrop_cover))
        assertEquals(false, widget.shows(R.id.widget_backdrop_cover_night))
        assertEquals(false, widget.shows(R.id.widget_backdrop_scrim))
        assertEquals(null, widget.findViewById<ImageView>(R.id.widget_backdrop_cover).imageTintList)
        assertEquals(true, widget.shows(R.id.widget_art))
    }

    @Test fun aDotsWidgetDrawsItsCoverInDots() {
        val size = WidgetSample.player
        val views = WidgetViews(context)
        val fit = views.fit(
            size.width,
            size.height,
            WidgetKind.NowPlaying,
            WidgetSetup(style = WidgetStyle.Dots),
            WidgetSample.music,
        )
        val side = views.px(fit.art)
        val pictures = WidgetBitmaps(scheme = blue, dots = mapOf(side to DayNightBitmap(picture(side), picture(side))))
        val widget = built(WidgetStyle.Dots, pictures, size)
        assertEquals(true, widget.shows(R.id.widget_art))
        assertEquals(false, widget.shows(R.id.widget_art_night))
        assertEquals(false, widget.shows(R.id.widget_backdrop_cover))
        val play = widget.cells().first { it.contentDescription == "Pause" }.findViewById<View>(R.id.widget_cell_shape)
        assertEquals(blue.vivid(56.0), play.backgroundTintList?.defaultColor)
    }

    /** As Android's media controls: the words in the cover's darkest neutral, play and the speaker in its accent. */
    @Test fun aWidgetInTheCoversColoursTakesThemForWordsAndPlay() {
        val widget = built(WidgetStyle.Colour, WidgetBitmaps(scheme = blue), WidgetSample.card)
        assertEquals(blue.neutral(10.0), (widget.findViewById<View>(R.id.widget_title) as TextView).currentTextColor)
        val play = widget.cells().first { it.contentDescription == "Pause" }
        val shape = play.findViewById<View>(R.id.widget_cell_shape)
        assertEquals(blue.accent(40.0), shape.backgroundTintList?.defaultColor)
        val speaker = widget.findViewById<ImageView>(R.id.widget_speaker_glyph)
        assertEquals(blue.accent(40.0), speaker.imageTintList?.defaultColor)
    }

    @Test fun shadedCellsTakeTheCoversWords() {
        val setup = WidgetSetup(cells = WidgetCells.All)
        val views = WidgetViews(context)
        val size = WidgetSample.card
        val fit = views.fit(size.width, size.height, WidgetKind.NowPlaying, setup, WidgetSample.music)
        val widget = views.build(1, setup, WidgetSample.music, listOf(fit), WidgetBitmaps(scheme = blue), false, false)
            .apply(context, FrameLayout(context))
        val next = widget.cells().first { it.contentDescription == "Next" }.findViewById<View>(R.id.widget_cell_shape)
        val shade = checkNotNull(next.backgroundTintList?.defaultColor)
        assertEquals(blue.neutral(10.0) and 0xFFFFFF, shade and 0xFFFFFF)
        assertEquals(31, shade ushr 24)
    }

    @Test fun aTallWidgetsButtonsTakeTwoRows() {
        val cells = drawn(WidgetSample.music, size = WidgetSample.tallCard).cells()
        assertEquals(5, cells.size)
        assertEquals(cells[0].parent, cells[2].parent)
        assertEquals(cells[3].parent, cells[4].parent)
        assertEquals(false, cells[2].parent == cells[3].parent)
    }

    @Test fun upNextNamesWhatItOpens() {
        val slots = listOf(WidgetSlot(WidgetButton.UpNext))
        assertEquals("Up next", drawn(WidgetSample.music, slots).button(1))
        assertEquals("Chapters", drawn(WidgetSample.book, slots).button(1))
    }

    @Test fun aPlayButtonNamesItsItem() {
        val widget = drawn(WidgetSample.music, WidgetSample.ownButtons, SizeF(240f, 240f))
        assertEquals("Quieter", widget.button(1))
        assertEquals("Continue listening", widget.button(3))
        assertEquals("Play Blue Hour", widget.button(4))
    }

    @Test fun theLevelStandsAtTheEndOfTheSpeakersLine() {
        val widget = drawn(WidgetSample.music)
        assertEquals("Kitchen", widget.text(R.id.widget_speaker))
        assertEquals("40", widget.text(R.id.widget_level))
        assertEquals(true, widget.shows(R.id.widget_level_glyph))
        assertEquals("silent", drawn(WidgetSample.music.copy(volume = 0)).text(R.id.widget_level))
        val phone = drawn(WidgetSample.music.copy(volume = null))
        assertEquals(false, phone.shows(R.id.widget_level))
        assertEquals(false, phone.shows(R.id.widget_level_glyph))
    }

    @Test fun aLongNameIsCutBeforeTheLevel() {
        val content = WidgetSample.music.copy(speaker = "The long room downstairs by the garden door")
        val widget = drawn(content).apply { measured(WidgetSample.card) }
        val level = widget.findViewById<TextView>(R.id.widget_level)
        assertEquals(0, level.layout.getEllipsisCount(0))
        assertEquals(true, widget.findViewById<TextView>(R.id.widget_speaker).layout.getEllipsisCount(0) > 0)
    }

    @Test fun playAndPauseShowWhatTheyDo() {
        val playing = drawn(WidgetSample.music)
        assertEquals(true, playing.cells()[1].shows(R.id.widget_glyph))
        assertEquals("Pause", playing.button(2))
        assertEquals("Play", drawn(WidgetSample.music.copy(playing = false)).button(2))
    }

    @Test fun whatDoesNotFitGivesWayWhole() {
        val widget = drawn(WidgetSample.music, WidgetSample.ownButtons)
        assertEquals(3, widget.cells().size)
    }

    @Test fun noButtonsLeaveTheWordsAlone() {
        val widget = drawn(WidgetSample.music, emptyList())
        assertEquals(0, widget.cells().size)
        assertEquals(3, widget.findViewById<TextView>(R.id.widget_title).maxLines)
    }

    @Test fun nothingPlayingRestsWithTheBlackbird() {
        val widget = drawn(WidgetSample.idle)
        assertEquals("Amsel", widget.text(R.id.widget_title))
        assertEquals("Quiet", widget.text(R.id.widget_subtitle))
        assertEquals(true, widget.shows(R.id.widget_bird))
        assertEquals(0, widget.cells().size)
        assertEquals("Bedroom. Not playing", widget.contentDescription)
    }

    @Test fun signedOutAsksToSignIn() {
        val widget = drawn(WidgetSample.signedOut)
        assertEquals("Amsel", widget.text(R.id.widget_title))
        assertEquals("Sign in", widget.text(R.id.widget_subtitle))
        assertEquals(0, widget.cells().size)
    }

    @Test fun nothingPlayingKeepsOnlyButtonsThatStartSomething() {
        val starts = DefaultSlots + WidgetSample.ownButtons.filter { it.button.starts }
        val widget = drawn(WidgetSample.idle, starts)
        assertEquals(starts.count { it.button.starts }, widget.cells().size)
        assertEquals("Quiet", widget.text(R.id.widget_subtitle))
        assertEquals(false, widget.shows(R.id.widget_art_box))
    }

    @Test fun aFailureStandsWhereTheArtistStood() {
        val widget = drawn(WidgetSample.music.copy(failure = "Kitchen can't be reached."))
        assertEquals("Kitchen can't be reached.", widget.text(R.id.widget_subtitle))
    }

    @Test fun eachSizeTakesItsForm() {
        assertNotNull(drawn(WidgetSample.music, size = WidgetSample.tile).findViewById(R.id.widget_tile_cell))
        assertNotNull(drawn(WidgetSample.music, size = WidgetSample.bar).findViewById(R.id.widget_art))
        assertEquals(
            false,
            drawn(WidgetSample.music, size = WidgetSample.row, kind = WidgetKind.Buttons).shows(R.id.widget_words),
        )
    }

    @Test fun aTileIsItsButton() {
        val tile = drawn(WidgetSample.music, listOf(WidgetSlot(WidgetButton.PlayPause)), WidgetSample.tile)
        assertEquals("Pause", tile.contentDescription)
    }

    @Test fun buttonsWithNothingToActOnGiveWay() {
        val shown = { content: WidgetContent -> drawn(content, size = WidgetSample.player).cells().size }
        assertEquals(5, shown(WidgetSample.music))
        assertEquals(3, shown(WidgetSample.book))
    }

    @Test fun shuffleAndRepeatSayWhetherTheyAreOn() {
        val slots = listOf(WidgetButton.Shuffle, WidgetButton.Repeat, WidgetButton.Favourite).map { WidgetSlot(it) }
        val widget = drawn(WidgetSample.music.copy(shuffle = true, repeat = RepeatMode.One), slots)
        assertEquals("Shuffle, on", widget.button(1))
        assertEquals("Repeat, One song", widget.button(2))
        assertEquals("Favourite, on", widget.button(3))
    }

    @Test fun theWidgetSaysWhatPlaysWhere() {
        assertEquals(
            "Lanterns, Marlene Vogt. Playing on Kitchen. Volume, 40\u00A0%",
            drawn(WidgetSample.music).said(android.R.id.background),
        )
    }

    @Test fun theTypeIsTheLayouts() {
        val px = { sp: Float ->
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
        }
        val sizes = listOf(
            WidgetSample.card to WordSize.Regular.scale,
            SizeF(172f, 260f) to WordSize.Large.scale,
            WidgetSample.strip to WordSize.Small.scale,
        )
        for ((size, scale) in sizes) {
            val widget = drawn(WidgetSample.music.copy(failure = "x"), DefaultSlots.takeLast(3), size)
            for ((id, line) in listOf(
                R.id.widget_speaker to WidgetLine.Speaker,
                R.id.widget_title to WidgetLine.Title,
                R.id.widget_subtitle to WidgetLine.Subtitle,
                R.id.widget_time_still to WidgetLine.Subtitle,
            )) {
                val view = widget.findViewById<TextView>(id)
                assertEquals("$size", px(line.sizeSp * scale), view.textSize, 0.5f)
                assertEquals("$size", px(line.lineHeightSp * scale), view.lineHeight.toFloat(), 1f)
                assertEquals("$size", line.weight, view.typeface.weight)
            }
        }
    }

    @Test fun theSizesAreTheLayouts() {
        val sizes = listOf(
            R.dimen.widget_padding to WidgetSizes.PADDING,
            R.dimen.widget_padding_out to -WidgetSizes.PADDING,
            R.dimen.widget_reach_out to WidgetSizes.REACH - WidgetSizes.PADDING,
            R.dimen.widget_cell_gap to WidgetSizes.GAP,
            R.dimen.widget_cell_inset to WidgetSizes.GAP / 2,
            R.dimen.widget_cell_inset_out to -WidgetSizes.GAP / 2,
            R.dimen.widget_cell_height to WidgetSizes.CELL_HEIGHT,
            R.dimen.widget_bar_cell to WidgetSizes.BAR_CELL,
            R.dimen.widget_tile_side to WidgetSizes.PADDING - WidgetSizes.GAP / 2,
            R.dimen.widget_words_lead to WidgetSizes.LEAD,
            R.dimen.widget_words_lead_out to -WidgetSizes.LEAD,
            R.dimen.widget_words_lead_out_half to -WidgetSizes.LEAD / 2,
            R.dimen.widget_art_to_words to WidgetSizes.ART_TO_WORDS,
            R.dimen.widget_art_to_words_lead to WidgetSizes.ART_TO_WORDS - WidgetSizes.LEAD,
        )
        val resources = context.resources
        for ((id, dp) in sizes) {
            val drawn = resources.getDimension(id) / resources.displayMetrics.density
            assertEquals(resources.getResourceEntryName(id), dp, drawn, 0.01f)
        }
    }

    @Test fun whatPlaysCanFollowTheButtons() {
        val widget = drawn(WidgetSample.music, setup = WidgetSetup(words = WidgetWordsPosition.After))
        assertEquals(true, widget.shows(R.id.widget_cells_start))
        assertEquals(false, widget.shows(R.id.widget_cells_end))
        assertEquals(3, widget.cells().size)
    }

    @Test fun withoutWhatPlaysTheButtonsFillTheWidget() {
        val four = DefaultSlots.take(4)
        val widget = drawn(WidgetSample.music, setup = WidgetSetup(slots = four, showsWords = false))
        assertEquals(false, widget.shows(R.id.widget_words))
        val cells = widget.cells()
        assertEquals(4, cells.size)
        assertEquals(cells[0].parent, cells[1].parent)
        assertEquals(false, cells[1].parent == cells[2].parent)
    }

    @Test fun aStripKeepsTheSpeakerOverTheTitle() {
        val widget = drawn(WidgetSample.music, size = WidgetSample.strip)
        assertEquals(true, widget.shows(R.id.widget_speaker_row))
        assertEquals("Lanterns", widget.text(R.id.widget_title))
    }

    @Test fun signedOutAWidgetOfButtonsRestsWithTheBlackbird() {
        val widget = drawn(WidgetSample.signedOut, setup = WidgetSetup(showsWords = false))
        assertEquals(true, widget.shows(R.id.widget_bird))
        assertEquals(0, widget.cells().size)
    }
}
