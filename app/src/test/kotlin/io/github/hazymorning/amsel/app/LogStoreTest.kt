package io.github.hazymorning.amsel.app

import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.platformLogWriter
import java.io.IOException
import java.time.LocalDateTime
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val log by lazy { LogStore(folder.root.resolve("log")) { LocalDateTime.of(2026, 12, 30, 10, 15, 2) } }
    private val android = Thread.getDefaultUncaughtExceptionHandler()

    @After fun stop() {
        Thread.setDefaultUncaughtExceptionHandler(android)
        Logger.setLogWriters(platformLogWriter())
        Logger.setMinSeverity(Severity.Verbose)
    }

    private fun say(message: String, error: Throwable? = null) = log.log(Severity.Warn, message, "Phone", error)

    @Test fun aLineSaysWhenWhereWhatAndWhy() {
        say("Not ready")
        say("A play failed", IOException("Connection failed", IllegalStateException("closed\nat once")))
        assertEquals(
            "12-30 10:15:02.000 W Phone: Not ready\n" +
                "12-30 10:15:02.000 W Phone: A play failed: IOException Connection failed: IllegalStateException closed\n",
            log.read(),
        )
    }

    @Test fun whatShouldNotFailComesWithItsTrace() {
        log.log(Severity.Error, "Decoding failed", "Audio", IllegalStateException("No codec"))
        val lines = log.read().lines()
        assertEquals("12-30 10:15:02.000 E Audio: Decoding failed", lines[0])
        assertEquals("java.lang.IllegalStateException: No codec", lines[1])
        assertTrue(lines[2], lines[2].contains("at ${LogStoreTest::class.java.name}"))
    }

    @Test fun whatRepeatsIsCounted() {
        repeat(3) { say("No sound") }
        assertEquals("12-30 10:15:02.000 W Phone: No sound\n  and 2 times more\n", log.read())
        say("Leaves")
        assertEquals(
            "12-30 10:15:02.000 W Phone: No sound\n  and 2 times more\n12-30 10:15:02.000 W Phone: Leaves\n",
            log.read(),
        )
    }

    @Test fun whatRepeatsForHoursIsLeftOut() {
        assertFalse(log.isLoggable("ClockSync", Severity.Info))
        assertTrue(log.isLoggable("ClockSync", Severity.Warn))
        assertTrue(log.isLoggable("Phone", Severity.Info))
        assertFalse(log.isLoggable("Phone", Severity.Debug))
    }

    @Test fun theNewestStaysTheOldestGoes() {
        val words = "a line of the log ".repeat(50)
        repeat(1_500) {
            say("$it $words")
            if (it % 100 == 0) log.read()
        }
        val kept = log.read()
        assertTrue("${kept.length}", kept.length in 256 * 1024..768 * 1024)
        assertTrue(kept.lines().dropLast(1).last().contains("Phone: 1499 "))
        assertFalse(kept.contains("Phone: 0 "))
    }

    @Test fun aCrashIsWrittenBeforeAndroidEndsTheApp() {
        var atTheEnd = ""
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> atTheEnd = folder.root.resolve("log/log.txt").readText() }
        log.start(CoroutineScope(Job()), version = "1.0", debug = false)
        Logger.withTag("Phone").i { "Joins" }
        thread(name = "audio") { throw IllegalStateException("No sink") }.join()
        val lines = atTheEnd.lines()
        assertTrue(atTheEnd, lines[0].endsWith("I App: Amsel 1.0 starts"))
        assertTrue(atTheEnd, lines[1].endsWith("I Phone: Joins"))
        assertTrue(atTheEnd, lines[2].endsWith("A App: Amsel crashed on audio"))
        assertEquals("java.lang.IllegalStateException: No sink", lines[3])
        assertTrue(atTheEnd, lines[4].contains("at ${LogStoreTest::class.java.name}"))
    }

    @Test fun nothingIsLeftOnceCleared() {
        say("Not ready")
        log.read()
        say("Still not")
        log.clear()
        assertEquals("", log.read())
        assertFalse(folder.root.resolve("log").exists())
    }
}
