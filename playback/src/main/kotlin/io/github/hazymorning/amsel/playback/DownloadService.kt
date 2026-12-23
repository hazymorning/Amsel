package io.github.hazymorning.amsel.playback

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.hazymorning.amsel.data.downloads.Download
import io.github.hazymorning.amsel.data.downloads.DownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null

    private val stop by lazy {
        PendingIntent.getService(
            this,
            0,
            Intent(this, DownloadService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private val open by lazy {
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        channel()
        PlaybackGraph.instance.onServiceCreated()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val downloads = PlaybackGraph.instance.downloads
        if (intent?.action == STOP) {
            val going = downloads.all.value.filterValues { it.state !is DownloadState.Done }.keys
            scope.launch(Dispatchers.IO) { going.forEach(downloads::remove) }
        }
        val allowed = startIfAllowed { startForeground(notification(shownOf(downloads.all.value))) }
        if (!allowed) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (work?.isActive != true) {
            work = scope.launch {
                val shown = launch {
                    downloads.all.map(::shownOf).distinctUntilChanged().collect { show(notification(it)) }
                }
                withContext(Dispatchers.IO) { downloads.work() }
                shown.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ID, notification)
        }
    }

    private fun show(notification: Notification) =
        getSystemService(NotificationManager::class.java).notify(ID, notification)

    private data class Shown(val left: Int, @StringRes val text: Int?, val progress: Int?)

    private fun shownOf(downloads: Map<String, Download>): Shown {
        val states = downloads.values.map { it.state }
        val left = states.count { it is DownloadState.Waiting || it is DownloadState.Running }
        val running = states.filterIsInstance<DownloadState.Running>().firstOrNull()
        val waiting = states.filterIsInstance<DownloadState.Waiting>().firstOrNull()
        val text = when {
            running != null -> null
            waiting?.offline == true -> R.string.download_waiting_network
            waiting?.forWifi == true -> R.string.download_waiting_wifi
            else -> null
        }
        val progress = running?.let { (it.fraction * PROGRESS_MAX).toInt() / STEP * STEP }
        return Shown(left, text, progress)
    }

    private fun notification(shown: Shown): Notification = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
        .setContentTitle(resources.getQuantityString(R.plurals.download_title, shown.left.coerceAtLeast(1), shown.left))
        .setContentText(shown.text?.let(::getString))
        .setProgress(PROGRESS_MAX, shown.progress ?: 0, shown.progress == null && shown.text == null)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setContentIntent(open)
        .addAction(0, getString(R.string.download_stop), stop)
        .build()

    private fun channel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.download_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    companion object {
        private const val ID = 2
        private const val CHANNEL = "downloads"
        private const val STOP = "stop"
        private const val PROGRESS_MAX = 1000
        private const val STEP = 10

        fun start(context: Context) {
            startIfAllowed {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            }
        }

        /** Android refuses it to an app in the background: the download goes on when Amsel is opened again. */
        private inline fun startIfAllowed(start: () -> Unit): Boolean = try {
            start()
            true
        } catch (e: IllegalStateException) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                e !is ForegroundServiceStartNotAllowedException
            ) {
                throw e
            }
            false
        }
    }
}
