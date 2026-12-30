package io.github.hazymorning.amsel.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.PlaybackPendingIntentBuilder
import com.google.common.collect.ImmutableList
import java.util.UUID

/**
 * The buttons of Amsel's widget and, below Android 13, of its notification press a media key, as a headset or a car does
 * and through the same exported service. Theirs carry this mark, which no one else can know.
 */
object OwnPress {
    private const val MARK = "io.github.hazymorning.amsel.OWN_PRESS"
    private val secret = UUID.randomUUID().toString()

    internal val extras: Bundle get() = Bundle().apply { putString(MARK, secret) }

    internal fun isMarked(press: Intent): Boolean = press.getStringExtra(MARK) == secret

    /** Starts the service in the foreground, which a widget's tap may do from the background. */
    fun play(context: Context): Intent = Intent(Intent.ACTION_MEDIA_BUTTON)
        .setClass(context, PlaybackService::class.java)
        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        .putExtras(extras)
}

/** The notification as Media3 draws it, its buttons marked as Amsel's own. */
@OptIn(UnstableApi::class)
internal class OwnNotificationProvider(
    private val service: MediaSessionService,
    private val default: MediaNotification.Provider = DefaultMediaNotificationProvider(service),
) : MediaNotification.Provider by default {
    override fun createNotification(
        mediaSession: MediaSession,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification = default.createNotification(
        mediaSession,
        mediaButtonPreferences,
        MarkedActions(service, actionFactory),
        onNotificationChangedCallback,
    )
}

@OptIn(UnstableApi::class)
private class MarkedActions(private val service: MediaSessionService, actions: MediaNotification.ActionFactory) :
    MediaNotification.ActionFactory by actions {
    override fun createMediaAction(mediaSession: MediaSession, icon: IconCompat, title: CharSequence, command: Int) =
        NotificationCompat.Action(icon, title, createMediaActionPendingIntent(mediaSession, command))

    override fun createMediaActionPendingIntent(mediaSession: MediaSession, command: Int): PendingIntent =
        press(mediaSession, command, OwnPress.extras)

    override fun createNotificationDismissalIntent(mediaSession: MediaSession): PendingIntent {
        val dismissed = OwnPress.extras.apply { putBoolean(MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY, true) }
        return press(mediaSession, Player.COMMAND_STOP, dismissed)
    }

    private fun press(session: MediaSession, command: Int, extras: Bundle): PendingIntent =
        PlaybackPendingIntentBuilder(service, command, service.javaClass)
            .setStartAsForegroundService(!session.player.playWhenReady)
            .setSessionId(session.id)
            .setExtras(extras)
            .build()
}
