package io.github.hazymorning.amsel.app

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.platformLogWriter
import io.github.hazymorning.amsel.data.unlessStorageFull
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** What Amsel did last, up to half a megabyte, kept on the phone for the person to send with a problem. */
class LogStore(private val folder: File, private val now: () -> LocalDateTime = LocalDateTime::now) : LogWriter() {
    private class Line(
        val at: LocalDateTime,
        val severity: Severity,
        val tag: String,
        val message: String,
        val error: Throwable?,
    )

    private val file = File(folder, "log.txt")
    private val before = File(folder, "before.txt")
    private val waiting = ConcurrentLinkedQueue<Line>()
    private val arrived = Channel<Unit>(Channel.CONFLATED)

    // What fails with every bit of the audio is told once and counted, or it would soon be all the log holds.
    private var last = ""
    private var repeats = 0

    fun start(scope: CoroutineScope, version: String, debug: Boolean) {
        Logger.setMinSeverity(if (debug) Severity.Verbose else Severity.Info)
        Logger.setLogWriters(listOfNotNull(this, platformLogWriter().takeIf { debug }))
        Logger.withTag(TAG).i { "Amsel $version starts" }
        scope.launch(Dispatchers.IO) { for (line in arrived) write() }
        val android = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                log(Severity.Assert, "Amsel crashed on ${thread.name}", TAG, error)
                write()
            } finally {
                android?.uncaughtException(thread, error)
            }
        }
    }

    // Sendspin tells of every reading of the server's clock it passes over, for hours.
    override fun isLoggable(tag: String, severity: Severity): Boolean =
        severity >= Severity.Info && (tag != "ClockSync" || severity >= Severity.Warn)

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        waiting += Line(now(), severity, tag, message, throwable)
        arrived.trySend(Unit)
    }

    @Synchronized
    fun read(): String {
        write()
        return listOf(before, file).filter(File::isFile).joinToString("") { it.readText() } + repeated()
    }

    @Synchronized
    fun clear() {
        waiting.clear()
        last = ""
        repeats = 0
        folder.deleteRecursively()
    }

    @Synchronized
    private fun write() {
        val lines = generateSequence(waiting::poll).joinToString("") { it.text() }
        if (lines.isEmpty()) return
        unlessStorageFull {
            folder.mkdirs()
            if (file.length() >= FILE_BYTES) file.renameTo(before)
            file.appendText(lines)
        }
    }

    private fun Line.text(): String {
        val why = when {
            error == null -> ""
            severity >= Severity.Error -> "\n${error.stackTraceToString().trimEnd()}"
            else -> error.reasons()
        }
        val said = "${severity.name.first()} $tag: ${(message + why).withoutPrivateParts()}\n"
        if (said == last) {
            repeats++
            return ""
        }
        val text = "${repeated()}${at.format(TIME)} $said"
        last = said
        repeats = 0
        return text
    }

    private fun repeated() = if (repeats > 0) "  and $repeats times more\n" else ""

    private fun Throwable.reasons(): String = generateSequence(this) { it.cause }.take(REASONS)
        .joinToString("") { ": ${it::class.simpleName} ${it.message?.lineSequence()?.first().orEmpty()}".trimEnd() }

    private companion object {
        const val TAG = "App"
        const val FILE_BYTES = 256 * 1024L
        const val REASONS = 4
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")
    }
}
