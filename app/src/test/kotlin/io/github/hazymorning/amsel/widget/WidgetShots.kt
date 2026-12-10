package io.github.hazymorning.amsel.widget

import android.util.SizeF
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.testing.ScreenshotTest
import io.github.hazymorning.amsel.testing.ShotVariant
import io.github.hazymorning.amsel.ui.theme.isNight
import org.junit.Test

class WidgetShots : ScreenshotTest() {
    @Test fun forms() = snap("widget", ShotVariant.entries) { HomeScreen { Forms() } }

    @Test fun looks() = snap("widget_looks", Days, qualifiers = "h1400dp") { HomeScreen { Looks() } }

    @Test fun fade() = snap("widget_fade", Days, qualifiers = "h1100dp") { HomeScreen { OnTheCover(WidgetStyle.Fade) } }

    @Test fun glow() = snap("widget_glow", Days, qualifiers = "h1100dp") { HomeScreen { OnTheCover(WidgetStyle.Glow) } }

    @Test fun dots() = snap("widget_dots", Days, qualifiers = "h1100dp") { HomeScreen { OnTheCover(WidgetStyle.Dots) } }

    @Test fun states() = snap("widget_states", ShotVariant.entries) { HomeScreen { States() } }

    @Test fun resting() = snap("widget_resting", Large, qualifiers = "h1000dp") { HomeScreen { Resting() } }

    @Test fun picker() = snap("widget_picker", Days) { HomeScreen { Picker() } }

    @Test fun roomy() = snap("widget_roomy") { HomeScreen { Roomy() } }

    @Test fun parts() = snap("widget_parts") { HomeScreen { Parts() } }

    @Test fun setup() = snap("widget_setup") { Setup() }

    @Test fun css() = snap("widget_css", Days, qualifiers = "h1150dp") { CssEditor() }

    @Composable
    private fun Forms() {
        val play = listOf(WidgetSlot(WidgetButton.PlayPause))
        val blueHour = listOf(WidgetSlot(WidgetButton.PlayItem, WidgetSample.blueHour))
        Widget(WidgetSetup(slots = play), WidgetSample.music, WidgetSample.tile, column = 0, row = 0)
        Widget(WidgetSetup(slots = blueHour), WidgetSample.music, WidgetSample.tile, column = 1, row = 0)
        Widget(WidgetSetup(), WidgetSample.music, WidgetSample.row, column = 2, row = 0, WidgetKind.Buttons)
        Widget(WidgetSetup(), WidgetSample.music, WidgetSample.card, column = 0, row = 1)
        Widget(WidgetSetup(slots = WidgetSample.ownButtons), WidgetSample.book, WidgetSample.card, column = 2, row = 1)
        Widget(WidgetSetup(), WidgetSample.music, WidgetSample.bar, column = 0, row = 3)
        Widget(
            WidgetSetup(slots = WidgetSample.ownButtons),
            WidgetSample.book,
            WidgetSample.player,
            column = 0,
            row = 4,
        )
        // Now Playing two and three cells wide in one row: what plays, without buttons.
        Widget(WidgetSetup(), WidgetSample.music, WidgetSample.row, column = 0, row = 6)
        Widget(WidgetSetup(), WidgetSample.music, SizeF(264f, 66f), column = 0, row = 7)
    }

    @Composable
    private fun Parts() {
        val after = WidgetSetup(words = WidgetWordsPosition.After)
        val pad = WidgetSetup(slots = DefaultSlots.take(4), showsWords = false)
        val small = SizeF(152f, 172f)
        Widget(after, WidgetSample.music, WidgetSample.card, column = 0, row = 0)
        Widget(pad, WidgetSample.music, WidgetSample.card, column = 2, row = 0)
        Widget(WidgetSetup(), WidgetSample.music, small, column = 0, row = 2)
        Widget(WidgetSetup(cells = WidgetCells.None), WidgetSample.music, small, column = 2, row = 2)
        Widget(WidgetSetup(), WidgetSample.music, WidgetSample.strip, column = 0, row = 4)
        Widget(after, WidgetSample.music, WidgetSample.bar, column = 0, row = 5)
        Widget(pad.copy(slots = DefaultSlots), WidgetSample.music, WidgetSample.bar, column = 0, row = 6)
    }

    /** The six looks one under another, each with the same cover, so only the look differs. */
    @Composable
    private fun Looks() {
        for ((i, style) in WidgetStyle.entries.withIndex()) {
            Widget(WidgetSetup(style = style), music("album/3"), WidgetSample.player, column = 0, row = 2 * i)
        }
    }

    /** One look behind every form, playing and at rest. */
    @Composable
    private fun OnTheCover(style: WidgetStyle) {
        val setup = WidgetSetup(style = style)
        val play = listOf(WidgetSlot(WidgetButton.PlayPause))
        Widget(setup, WidgetSample.music, WidgetSample.bar, column = 0, row = 0)
        Widget(setup, music("album/3"), WidgetSample.player, column = 0, row = 1)
        Widget(setup, music("album/7"), SizeF(264f, 204f), column = 0, row = 3)
        Widget(setup.copy(slots = play), music("album/11"), WidgetSample.tile, column = 3, row = 3)
        Widget(
            setup.copy(slots = DefaultSlots.takeLast(3)),
            music("playlist/4"),
            WidgetSample.tallCard,
            column = 0,
            row = 5,
        )
        Widget(setup.copy(slots = WidgetSample.ownButtons), WidgetSample.book, WidgetSample.card, column = 2, row = 5)
        Widget(setup, WidgetSample.idle, WidgetSample.row, column = 2, row = 7)
        Widget(setup, music("album/8"), WidgetSample.row, column = 0, row = 8)
        Widget(setup, music("album/2"), WidgetSample.strip, column = 0, row = 9)
    }

    private fun music(cover: String) = WidgetSample.music.copy(art = "sample:$cover", artLarge = "sample:$cover")

    @Composable
    private fun Roomy() {
        val seven = DefaultSlots + listOf(WidgetSlot(WidgetButton.Repeat), WidgetSlot(WidgetButton.Quieter))
        Widget(WidgetSetup(slots = seven), WidgetSample.music, WidgetSample.player, column = 0, row = 0)
        Widget(WidgetSetup(), WidgetSample.music, WidgetSample.tallCard, column = 0, row = 2)
        Widget(WidgetSetup(), WidgetSample.book, WidgetSample.tallCard, column = 2, row = 2)
        Widget(WidgetSetup(slots = seven), WidgetSample.music, WidgetSample.bar, column = 0, row = 5)
    }

    @Composable
    private fun States() {
        val play = listOf(WidgetSlot(WidgetButton.PlayPause))
        val starts = DefaultSlots + WidgetSample.ownButtons.filter { it.button.starts }
        val failed = WidgetSample.idle.copy(failure = "Nothing to continue")
        Widget(WidgetSetup(slots = play), WidgetSample.idle, WidgetSample.tile, column = 0, row = 0)
        Widget(WidgetSetup(), WidgetSample.signedOut, WidgetSample.tile, column = 1, row = 0)
        Widget(WidgetSetup(), WidgetSample.idle, WidgetSample.row, column = 2, row = 0)
        Widget(WidgetSetup(), WidgetSample.idle, WidgetSample.card, column = 0, row = 1)
        Widget(WidgetSetup(), WidgetSample.signedOut, WidgetSample.card, column = 2, row = 1)
        Widget(WidgetSetup(), WidgetSample.idle, WidgetSample.bar, column = 0, row = 3)
        Widget(WidgetSetup(slots = starts), failed, WidgetSample.player, column = 0, row = 4)
        Widget(WidgetSetup(slots = starts), WidgetSample.idle, WidgetSample.bar, column = 0, row = 6)
        Widget(WidgetSetup(), WidgetSample.idle, WidgetSample.strip, column = 0, row = 7)
    }

    @Composable
    private fun Resting() {
        val unreachable = WidgetSample.idle.copy(failure = "Can’t reach Music Assistant")
        Widget(WidgetSetup(), WidgetSample.idle, SizeF(264f, 96f), column = 0, row = 0)
        Widget(WidgetSetup(), WidgetSample.idle, WidgetSample.tile, column = 3, row = 0)
        Widget(WidgetSetup(), WidgetSample.idle, WidgetSample.player, column = 0, row = 1)
        Widget(WidgetSetup(), WidgetSample.idle, SizeF(264f, 204f), column = 0, row = 3)
        Widget(WidgetSetup(), WidgetSample.idle, SizeF(80f, 204f), column = 3, row = 3)
        Widget(WidgetSetup(), WidgetSample.idle, WidgetSample.tallCard, column = 0, row = 5)
        Widget(WidgetSetup(), unreachable, WidgetSample.tallCard, column = 2, row = 5)
    }

    @Composable
    private fun Picker() {
        val size = WidgetSample.card
        Box(Modifier.offset(x = Margin, y = Top).size(size.width.dp, size.height.dp)) {
            AndroidView(
                factory = { RemoteViews(it.packageName, R.layout.widget_preview_rest).apply(it, FrameLayout(it)) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    @Composable
    private fun HomeScreen(content: @Composable () -> Unit) {
        val wallpaper = if (MaterialTheme.colorScheme.isNight) NightWallpaper else DayWallpaper
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(wallpaper))) { content() }
    }

    @Composable
    private fun Widget(
        setup: WidgetSetup,
        look: WidgetContent,
        size: SizeF,
        column: Int,
        row: Int,
        kind: WidgetKind = WidgetKind.NowPlaying,
    ) {
        val context = LocalContext.current
        val night = MaterialTheme.colorScheme.isNight
        val views = remember(setup, look, size, night) {
            WidgetSample.drawn(context, setup, look, size, clearInk = !night, kind = kind)
        }
        Box(
            Modifier
                .offset(x = Margin + Pitch * column, y = Top + RowPitch * row)
                .size(size.width.dp, size.height.dp),
        ) {
            AndroidView(factory = { views.apply(it, FrameLayout(it)) }, modifier = Modifier.fillMaxSize())
        }
    }

    @Composable
    private fun Setup() {
        val context = LocalContext.current
        val setup = WidgetSetup(slots = WidgetSample.ownButtons)
        val picture = remember { WidgetSample.drawn(context, setup, WidgetSample.music, WidgetSample.card) }
        val state = WidgetSetupUiState(
            setup = setup,
            look = WidgetSample.music,
            picture = picture,
            size = WidgetSample.card,
            fits = 3,
            standing = setOf(1, 2, 3),
            speakers = Rooms,
            volumeLimit = 70,
        )
        WidgetSetupScreen(
            state,
            wallpaper = Wallpaper,
            onSheet = {},
            onRemove = {},
            onReorder = {},
            onShowWords = {},
            onMoveWords = {},
            onDone = {},
            onBack = {},
        )
    }

    @Composable
    private fun CssEditor() {
        val context = LocalContext.current
        val title = stringResource(R.string.player_not_playing)
        val sheet = remember { WidgetCss.parse(OwnSheet) }
        val pictures = remember {
            // As the controller draws them: at rest, and as it plays with every button it holds.
            val playing = WidgetContent().asPlaying(title)
            val theme = WidgetTheme(css = sheet)
            listOf(WidgetContent(), playing).map { look ->
                WidgetSample.drawn(context, WidgetSetup(), look, WidgetKind.NowPlaying.start, theme = theme)
            }
        }
        // Typed, not yet applied: Apply is the one filled button.
        WidgetCssEditorScreen(
            OwnSheet,
            WidgetCssEditorUiState(sheet.problems, pictures, Wallpaper),
            changed = true,
            resettable = true,
            onEdit = {},
            onApply = {},
            onReset = {},
            onBack = {},
        )
    }

    private companion object {
        /** Four cells 92 dp apart on a 411 dp phone; a widget is 12 dp smaller than its cells. */
        val Margin = 27.5.dp
        val Pitch = 92.dp
        val Top = 56.dp
        val RowPitch = 108.dp

        val DayWallpaper = listOf(Color(0xFFDDE4DA), Color(0xFFB7C0B2))
        val NightWallpaper = listOf(Color(0xFF283029), Color(0xFF141714))

        val Wallpaper = Color(0xFFC9D2C5)

        val OwnSheet = """
            |:root {
            |  --leaf: #33402f;
            |}
            |.widget {
            |  background: rgb(240 244 236 / 0.92);
            |  color: var(--leaf);
            |  border-radius: 16px;
            |}
            |.play {
            |  background: #55704c;
            |}
            |.bird {
            |  color: #55704c;
            |}
            |.title {
            |  color: red;
            |}
            |@media (prefers-color-scheme: dark) {
            |  .widget {
            |    background: #1e251c;
            |    color: #dbe5d4;
            |  }
            |}
            |
        """.trimMargin()

        val Rooms = listOf(WidgetSpeaker("kitchen", "Kitchen"), WidgetSpeaker("living", "Living room"))

        val Large = listOf(ShotVariant.Light, ShotVariant.LargeFont)
        val Days = listOf(ShotVariant.Light, ShotVariant.Dark)
    }
}
