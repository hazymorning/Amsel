package io.github.hazymorning.amsel.widget

import android.content.Context
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.MessageAction
import io.github.hazymorning.amsel.app.MessageController
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The store runs on Dispatchers.IO, outside the test scheduler, so its results are waited for. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WidgetCssStateTest {
    private val dir: File = Files.createTempDirectory("widget").toFile()
    private val store = WidgetStore(dir)
    private val messages = MessageController(MutableStateFlow(true))

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun anAppliedSheetHoldsAtOnceAndIsWritten() = runTest {
        var applied = 0
        val css = WidgetCssState(store, backgroundScope, { SystemTokens.None }) { applied++ }
        assertEquals("", css.current().text)
        css.apply(".widget { color: red }")
        css.apply(".widget { color: blue }")
        assertEquals(".widget { color: blue }", css.current().text)
        settle { applied > 0 }
        assertEquals(1, applied)
        assertEquals(".widget { color: blue }", store.css())
    }

    @Test fun textsGivesTheAppliedSheetThenEachOneApplied() = runTest {
        store.setCss(".bird { display: none }")
        val css = WidgetCssState(store, backgroundScope, { SystemTokens.None }) {}
        val seen = mutableListOf<String>()
        backgroundScope.launch { css.texts.collect { seen += it } }
        settle { seen.isNotEmpty() }
        css.apply("")
        runCurrent()
        assertEquals(listOf(".bird { display: none }", ""), seen)
    }

    @Test fun aSheetFollowsThePhonesColoursAndOnlyOneThatNamesThemReadsThem() = runTest {
        var tokens = Leaf
        var looked = 0
        val css = WidgetCssState(store, backgroundScope, { tokens.also { looked++ } }) {}
        css.apply(".widget { color: red }")
        css.current()
        assertEquals(0, looked)
        css.apply(".widget { color: var(--sys-on-surface) }")
        assertEquals(LEAF, css.current().color(InkRole.Words, night = false))
        assertFalse(css.recoloured())
        tokens = Moss
        assertTrue(css.recoloured())
        assertEquals(MOSS, css.current().color(InkRole.Words, night = false))
        assertFalse(css.recoloured())
    }

    @Test fun thePageAppliesItsSheetOnlyWhenAsked() = runTest {
        val widgets = controller()
        val page = WidgetCssEditorViewModel(widgets, messages) { null }
        settle { page.text != null }
        assertEquals(WidgetCss.Amsel, page.text)
        assertFalse(page.changed)
        assertFalse(page.resettable)
        page.edit(".widget { color: red }")
        assertTrue(page.changed)
        assertTrue(page.resettable)
        assertEquals("", widgets.css.current().text)
        page.apply()
        assertFalse(page.changed)
        assertEquals(".widget { color: red }", widgets.css.current().text)
        assertEquals(R.string.widget_css_applied, messages.pending.value.last().text)
        page.edit(".widget { color: red }".repeat(WidgetCss.MAX_LENGTH))
        assertEquals(WidgetCss.MAX_LENGTH, page.text?.length)
    }

    @Test fun amselsSheetAppliedStoresNone() = runTest {
        store.setCss(".widget { color: red }")
        val widgets = controller()
        val page = WidgetCssEditorViewModel(widgets, messages) { null }
        settle { page.text != null }
        assertEquals(".widget { color: red }", page.text)
        page.edit(WidgetCss.Amsel)
        page.apply()
        assertEquals("", widgets.css.current().text)
        settle { store.css().isEmpty() }
        assertEquals("", store.css())
    }

    @Test fun resetHoldsAtOnceAndUndoBringsBackThePageAndTheWidgets() = runTest {
        val widgets = controller()
        val page = WidgetCssEditorViewModel(widgets, messages) { null }
        settle { page.text != null }
        page.edit(".widget { color: red }")
        page.apply()
        page.edit(".widget { color: blue }")
        page.reset()
        assertEquals(WidgetCss.Amsel, page.text)
        assertEquals("", widgets.css.current().text)
        assertFalse(page.changed)
        assertFalse(page.resettable)
        val told = messages.pending.value.last()
        assertEquals(R.string.widget_css_reset_done, told.text)
        (told.action as MessageAction.Undo).run.invoke()
        assertEquals(".widget { color: blue }", page.text)
        assertEquals(".widget { color: red }", widgets.css.current().text)
        assertTrue(page.changed)
    }

    @Test fun thePageDrawsAgainOnlyWhereAnEditChangesTheWidgets() = runTest {
        val page = WidgetCssEditorViewModel(controller(), messages) { null }
        val drawn = mutableListOf<List<RemoteViews?>>()
        backgroundScope.launch {
            page.state.map { it.pictures }
                .filter { pictures -> pictures.all { it != null } }
                .distinctUntilChanged { shown, next -> shown === next }
                .collect { drawn += it }
        }
        settle { drawn.size == 1 }
        page.edit(".widget { color: red }")
        settle { drawn.size == 2 }
        page.edit(".widget { color: #f00 } /* the same red */")
        // Time enough to draw, were it drawn.
        settle(SETTLE_TRIES / 4) { drawn.size > 2 }
        assertEquals(2, drawn.size)
    }

    private fun TestScope.controller(): WidgetController {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return WidgetController(
            context,
            store,
            ImageLoader(context),
            backgroundScope,
            hands = { error("No taps here") },
            lastStarted = { null },
            source = { error("No widget follows here") },
        )
    }

    /** runCurrent, unlike advanceUntilIdle, also runs what waits in backgroundScope. */
    private suspend fun TestScope.settle(tries: Int = SETTLE_TRIES, done: suspend () -> Boolean) {
        repeat(tries) {
            testScheduler.runCurrent()
            if (done()) return
            Thread.sleep(SETTLE_STEP_MS)
        }
    }

    private companion object {
        const val SETTLE_TRIES = 200
        const val SETTLE_STEP_MS = 10L
        const val LEAF = 0xFF33402F.toInt()
        const val MOSS = 0xFF4F6A3B.toInt()
        val Leaf = SystemTokens(mapOf("--sys-on-surface" to "#33402f"), mapOf("--sys-on-surface" to "#dbe5d4"))
        val Moss = SystemTokens(mapOf("--sys-on-surface" to "#4f6a3b"), mapOf("--sys-on-surface" to "#a3b486"))
    }
}
