package io.github.hazymorning.amsel.widget

import android.content.Context
import androidx.annotation.DrawableRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.playback.SKIP_BACK_MS
import io.github.hazymorning.amsel.playback.SKIP_FORWARD_MS

internal class WidgetSlots(private val context: Context) {
    fun label(slot: WidgetSlot, look: WidgetContent): String {
        val res = context.resources
        return when (slot.button) {
            WidgetButton.PlayPause -> context.getString(if (look.playing) R.string.pause else R.string.play)

            WidgetButton.Next -> if (look.spoken) {
                res.getQuantityString(PlaybackR.plurals.forward_seconds, SKIP_FORWARD_S, SKIP_FORWARD_S)
            } else {
                context.getString(R.string.next)
            }

            WidgetButton.Previous -> if (look.spoken) {
                res.getQuantityString(PlaybackR.plurals.back_seconds, SKIP_BACK_S, SKIP_BACK_S)
            } else {
                context.getString(R.string.previous)
            }

            WidgetButton.UpNext -> context.getString(if (look.spoken) R.string.player_chapters else slot.button.label)

            WidgetButton.PlayItem -> slot.item?.let { context.getString(R.string.widget_play_item, it.title) }
                ?: context.getString(slot.button.label)

            WidgetButton.Favourite -> state(slot.button, look.favourite == true)

            WidgetButton.Shuffle -> state(slot.button, look.shuffle == true)

            WidgetButton.Repeat -> context.getString(
                R.string.widget_state,
                context.getString(slot.button.label),
                context.getString(
                    when (look.repeat) {
                        RepeatMode.All -> R.string.player_repeat_all
                        RepeatMode.One -> R.string.player_repeat_one
                        else -> R.string.player_repeat_off
                    },
                ),
            )

            else -> context.getString(slot.button.label)
        }
    }

    fun summary(look: WidgetContent): String {
        if (look.resting) {
            val where = look.speaker.takeIf { look.signedIn }?.ifBlank { null } ?: context.getString(R.string.app_name)
            val why = look.failure
                ?: context.getString(if (look.signedIn) R.string.player_not_playing else R.string.setup_sign_in)
            return "$where. $why"
        }
        val volume = look.volume?.let { ". " + context.getString(R.string.player_volume_now, it) }.orEmpty()
        val what = listOfNotNull(look.title, look.subtitle).joinToString(", ")
        val where = look.speaker.ifBlank { return what }
        val said = if (look.playing) R.string.widget_summary_playing else R.string.widget_summary_paused
        return context.getString(said, what, where) + volume
    }

    private fun state(button: WidgetButton, on: Boolean): String = context.getString(
        R.string.widget_state,
        context.getString(button.label),
        context.getString(if (on) R.string.widget_on else R.string.widget_off),
    )

    private companion object {
        const val SKIP_FORWARD_S = (SKIP_FORWARD_MS / 1000).toInt()
        const val SKIP_BACK_S = (SKIP_BACK_MS / 1000).toInt()
    }
}

/** A resting widget's line under "Amsel": a failed tap's message while it stands, else why it rests, in a word. */
internal fun restLine(context: Context, look: WidgetContent): String = look.failure
    ?: context.getString(if (look.signedIn) R.string.widget_at_rest else R.string.setup_sign_in)

@DrawableRes
internal fun WidgetButton.glyphFor(look: WidgetContent): Int = when {
    this == WidgetButton.PlayPause -> if (look.playing) R.drawable.ic_pause_slim else R.drawable.ic_play
    this == WidgetButton.Next && look.spoken -> R.drawable.ic_skip_forward
    this == WidgetButton.Previous && look.spoken -> R.drawable.ic_skip_back
    this == WidgetButton.UpNext && look.spoken -> R.drawable.ic_chapters
    this == WidgetButton.Favourite && look.favourite == true -> R.drawable.ic_favorite_filled
    this == WidgetButton.Repeat && look.repeat == RepeatMode.One -> R.drawable.ic_repeat_one
    else -> glyph
}

internal fun WidgetButton.isOff(look: WidgetContent): Boolean = when (this) {
    WidgetButton.Shuffle -> look.shuffle != true
    WidgetButton.Repeat -> look.repeat == RepeatMode.Off
    else -> false
}

/** While nothing plays only a button that starts something does anything. */
internal fun WidgetButton.availableIn(look: WidgetContent): Boolean = when {
    !look.signedIn -> false
    look.title == null -> starts
    this == WidgetButton.Favourite -> look.favourite != null
    this == WidgetButton.Shuffle -> look.shuffle != null
    this == WidgetButton.Repeat -> look.repeat != null
    else -> true
}
