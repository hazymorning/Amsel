package io.github.hazymorning.amsel

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import kotlinx.coroutines.launch

open class AmselApp :
    Application(),
    SingletonImageLoader.Factory {
    val graph: AppGraph by lazy { createGraph() }

    protected open fun createGraph(): AppGraph = AppGraph(this)

    override fun onCreate() {
        super.onCreate()
        startGraph()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    graph.data.session.setForeground(true)
                    graph.scope.launch { if (graph.data.prefs.current().followPlaying) graph.playOn.followPlaying() }
                }

                override fun onStop(owner: LifecycleOwner) {
                    graph.data.session.setForeground(false)
                    graph.messages.dropUnread()
                }
            },
        )
        // The socket can drop while the phone sleeps: reconnected at screen-on, so the notification and widgets are
        // current before the app is opened again.
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = graph.data.session.tryAgain()
            },
            IntentFilter(Intent.ACTION_SCREEN_ON),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    protected open fun startGraph() = graph.start()

    override fun newImageLoader(context: PlatformContext): ImageLoader = graph.imageLoader
}

val android.content.Context.graph: AppGraph get() = (applicationContext as AmselApp).graph
