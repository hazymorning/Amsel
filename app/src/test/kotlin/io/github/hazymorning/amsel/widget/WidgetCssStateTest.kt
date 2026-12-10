package io.github.hazymorning.amsel.widget

import android.content.Context
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun anEditHoldsAtOnceAndIsWrittenOnceTypingPauses() = runTest {
        var written = 0
        val css = WidgetCssState(store, backgroundScope) { written++ }
        assertEquals("", css.current().text)
        css.edit(".widget { color: red }")
        css.edit(".widget { color: blue }")
        assertEquals(".widget { color: blue }", css.current().text)
        advanceTimeBy(PAUSE_MS - 1)
        runCurrent()
        assertEquals("", store.css())
        advanceTimeBy(1)
        settle { written > 0 }
        assertEquals(1, written)
        assertEquals(".widget { color: blue }", store.css())
    }

    @Test fun sheetsGivesTheStoredSheetThenEachEdit() = runTest {
        store.setCss(".bird { display: none }")
        val css = WidgetCssState(store, backgroundScope) {}
        val seen = mutableListOf<String>()
        backgroundScope.launch { css.sheets.collect { seen += it.text } }
        settle { seen.isNotEmpty() }
        css.edit("")
        runCurrent()
        assertEquals(listOf(".bird { display: none }", ""), seen)
    }

    @Test fun thePageShowsAmselsSheetAndStoresNoneForIt() = runTest {
        val widgets = controller()
        val page = WidgetCssEditorViewModel(widgets) { null }
        settle { page.text != null }
        assertEquals(WidgetCss.Amsel, page.text)
        page.edit(".widget { color: red }")
        assertEquals(".widget { color: red }", widgets.css.current().text)
        page.edit(".widget { color: red }".repeat(WidgetCss.MAX_LENGTH))
        assertEquals(WidgetCss.MAX_LENGTH, page.text?.length)
        page.reset()
        assertEquals(WidgetCss.Amsel, page.text)
        assertEquals("", widgets.css.current().text)
    }

    @Test fun thePageDrawsAgainOnlyWhereAnEditChangesTheWidgets() = runTest {
        val page = WidgetCssEditorViewModel(controller()) { null }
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
    private fun TestScope.settle(tries: Int = SETTLE_TRIES, done: () -> Boolean) {
        repeat(tries) {
            testScheduler.runCurrent()
            if (done()) return
            Thread.sleep(SETTLE_STEP_MS)
        }
    }

    private companion object {
        /** As WidgetCssState waits for typing to pause. */
        const val PAUSE_MS = 600L
        const val SETTLE_TRIES = 200
        const val SETTLE_STEP_MS = 10L
    }
}
