package io.github.hazymorning.amsel.app

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import co.touchlab.kermit.Severity
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.graph
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ReportControllerTest {
    @get:Rule val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val graph = app.graph
    private val messages = MessageController(MutableStateFlow(true))
    private val log by lazy { LogStore(folder.root.resolve("log")) }
    private val report by lazy {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        ReportController(app, graph.data, graph.playbackGraph.phone, log, messages, scope)
    }

    private suspend fun started(): Intent {
        while (true) shadowOf(app).nextStartedActivity?.let { return it } ?: delay(20)
    }

    private fun assertReport(text: String) {
        val lines = text.lines()
        assertTrue(text, lines[0].startsWith("Amsel "))
        assertTrue(text, lines[1].endsWith(", Android 16 (36)"))
        assertEquals("Music Assistant: Restoring", lines[2])
        assertEquals("This phone: Sendspin off, a join waits for a network, not listed", lines[4])
        assertTrue(text, "W Phone: Not ready" in text)
    }

    @Test fun theLogIsSharedAsAFileWithWhatAReportNeeds() = runBlocking {
        log.log(Severity.Warn, "Not ready", "Phone", null)
        report.share(Robolectric.buildActivity(Activity::class.java).setup().get())
        val chooser = withTimeout(10_000) { started() }
        val send = requireNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        val uri = requireNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals("text/plain", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue("$uri", Regex("""amsel-log-\d{4}-\d\d-\d\d-\d{4}\.txt""").matches(uri.lastPathSegment.orEmpty()))
        assertReport(requireNotNull(app.contentResolver.openInputStream(uri)).reader().use { it.readText() })
    }

    @Test fun aSavedLogLeadsToGitHub() = runBlocking {
        log.log(Severity.Warn, "Not ready", "Phone", null)
        val file = folder.newFile("kept.txt")
        var opened = 0
        report.save(Uri.fromFile(file)) { opened++ }
        val message = withTimeout(10_000) { messages.pending.first { it.isNotEmpty() } }.single()
        assertEquals(R.string.report_saved, message.text)
        message.action?.run?.invoke()
        assertEquals(1, opened)
        assertReport(file.readText())
    }

    @Test fun aLogThatCannotBeSavedSaysSo() = runBlocking {
        report.save(Uri.fromFile(File(folder.root, "none/kept.txt"))) {}
        val message = withTimeout(10_000) { messages.pending.first { it.isNotEmpty() } }.single()
        assertEquals(R.string.report_not_saved, message.text)
    }

    @Test fun signingOutLeavesNeitherTheLogNorACopy() = runBlocking {
        log.log(Severity.Warn, "Not ready", "Phone", null)
        log.read()
        val copy = app.cacheDir.resolve("log/amsel-log.txt").apply {
            parentFile?.mkdirs()
            writeText("Not ready")
        }
        report.clear()
        assertFalse(copy.exists())
        assertEquals("", log.read())
    }
}
