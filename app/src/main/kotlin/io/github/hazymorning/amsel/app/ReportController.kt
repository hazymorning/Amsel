package io.github.hazymorning.amsel.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.BuildConfig
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.playback.PhoneSpeaker
import java.io.File
import java.io.IOException
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hands the log on, headed by what a report needs to say: which Amsel, on which phone, with which server. */
class ReportController(
    private val app: Context,
    private val data: DataGraph,
    private val phone: PhoneSpeaker,
    private val log: LogStore,
    private val messages: MessageController,
    private val scope: CoroutineScope,
) {
    private val shared = File(app.cacheDir, "log")

    val fileName: String get() = "amsel-log-${OffsetDateTime.now().format(FILE_TIME)}.txt"

    /** A hang or a kill leaves no trace but what Android says of the last run. */
    suspend fun noteLastRun() = withContext(Dispatchers.IO) {
        lastExit()?.let { exit -> Logger.withTag("App").i { exit } }
    }

    /** [from] is the screen that asked. */
    fun share(from: Context) = keep {
        shared.deleteRecursively()
        shared.mkdirs()
        val file = File(shared, fileName)
        file.writeText(report())
        val send = Intent(Intent.ACTION_SEND)
            .setType(TYPE)
            .putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(app, "${app.packageName}.log", file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        from.startActivity(Intent.createChooser(send, null))
    }

    fun save(to: Uri, openGitHub: () -> Unit) = keep {
        val out = app.contentResolver.openOutputStream(to, "wt") ?: throw IOException("Nothing to write to")
        out.writer().use { it.write(report()) }
        messages.post(Message(R.string.report_saved, null, MessageAction(R.string.github, openGitHub)))
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        log.clear()
        shared.deleteRecursively()
    }

    private fun keep(write: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            try {
                write()
            } catch (e: IOException) {
                messages.show(R.string.report_not_saved)
            }
        }
    }

    internal fun report(): String = (head() + "" + log.read()).joinToString("\n")

    private fun head(): List<String> {
        val power = app.getSystemService(PowerManager::class.java)
        val activity = app.getSystemService(ActivityManager::class.java)
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val dataSaver = connectivity.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        return listOf(
            "Amsel ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})",
            "Music Assistant: ${server()}",
            "Network: ${data.network.description}",
            "This phone: ${phone.description}",
            "Battery saver ${onOff(power.isPowerSaveMode)}, data saver ${onOff(dataSaver)}, " +
                "background use restricted ${onOff(activity.isBackgroundRestricted)}, " +
                "battery optimisation ${onOff(!power.isIgnoringBatteryOptimizations(app.packageName))}",
            OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString(),
        )
    }

    private fun server(): String {
        val said = when (val state = data.session.state.value) {
            is SessionState.Ready -> "${state.server.serverVersion}, schema ${state.server.schemaVersion}"
            else -> state::class.simpleName
        }
        return listOfNotNull(said, data.session.address.value?.baseUrl?.scheme).joinToString()
    }

    private fun lastExit(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val activity = app.getSystemService(ActivityManager::class.java)
        val exit = activity.getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return null
        val hang = if (exit.reason == ApplicationExitInfo.REASON_ANR) mainThread(exit) else null
        return listOfNotNull("The last run: $exit", hang).joinToString("\n")
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun mainThread(exit: ApplicationExitInfo): String? = try {
        exit.traceInputStream?.bufferedReader()?.useLines { lines ->
            lines.dropWhile { !it.startsWith("\"main\"") }.takeWhile(String::isNotBlank).take(TRACE_LINES)
                .joinToString("\n")
        }
    } catch (e: IOException) {
        null
    }

    private fun onOff(on: Boolean) = if (on) "on" else "off"

    companion object {
        const val TYPE = "text/plain"
        private const val TRACE_LINES = 100
        private val FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
    }
}
