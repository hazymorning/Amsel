package io.github.hazymorning.amsel.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.playback.failureText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class WidgetTapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TAP) return
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val slot = intent.getIntExtra(SLOT, -1)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || slot !in 0 until MAX_BUTTONS) return
        val shownPlaying = intent.getBooleanExtra(SHOWN_PLAYING, false)
        val pending = goAsync()
        val graph = context.graph
        graph.scope.launch(Dispatchers.Main) {
            try {
                withTimeoutOrNull(BUDGET_MS) { graph.widgets.tap(widgetId, slot, shownPlaying) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAP = "io.github.hazymorning.amsel.widget.TAP"
        private const val SLOT = "slot"
        private const val SHOWN_PLAYING = "shown_playing"

        private const val BUDGET_MS = 9_000L

        fun pending(context: Context, widgetId: Int, slot: Int, shownPlaying: Boolean): PendingIntent {
            val intent = Intent(context, WidgetTapReceiver::class.java)
                .setAction(TAP)
                .setData("amsel-widget://$widgetId/$slot".toUri())
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .putExtra(SLOT, slot)
                .putExtra(SHOWN_PLAYING, shownPlaying)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}

internal class WidgetTapHandler(
    private val context: Context,
    private val states: StateButtonHandler,
    private val source: WidgetSource,
) {
    suspend fun tap(
        button: WidgetSlot,
        transport: WidgetTransport,
        shownPlaying: Boolean,
        shown: suspend () -> WidgetContent?,
        say: (String) -> Unit,
    ) {
        transport.wake()
        try {
            when (button.button) {
                WidgetButton.PlayPause -> if (shownPlaying) transport.pause() else transport.play()

                WidgetButton.Next -> transport.next()

                WidgetButton.Previous -> transport.previous()

                WidgetButton.Quieter, WidgetButton.Louder, WidgetButton.Shuffle, WidgetButton.Repeat,
                WidgetButton.Favourite,
                -> (shown()?.let { states.tap(button.button, it) } as? StateButtonHandler.Refusal.AtLimit)
                    ?.let { say(limitText(it.limit)) }

                WidgetButton.ContinueListening -> source.lastStarted()?.let { transport.play(it) }
                    ?: say(context.getString(R.string.widget_nothing_to_continue))

                WidgetButton.PlayItem -> button.item?.let { transport.play(it) }

                WidgetButton.Speakers, WidgetButton.UpNext, WidgetButton.Group -> Unit
            }
        } catch (e: MaException) {
            say(context.getString(failureText(e, play = true)))
        } catch (e: CommandNotOfferedException) {
            // With the server reached, the speaker takes no such command now (a station's next): nothing to say.
            if (!source.connected) say(context.getString(PlaybackR.string.error_not_connected))
        }
    }

    private fun limitText(limit: Int): String =
        context.getString(R.string.widget_at_limit, context.getString(R.string.player_volume_percent, limit))
}
