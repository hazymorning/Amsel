package io.github.hazymorning.amsel.widget

import android.content.Context
import androidx.annotation.DrawableRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.playback.skipBackText
import io.github.hazymorning.amsel.playback.skipForwardText

internal fun WidgetSlot.label(context: Context, content: WidgetContent): String {
    val label = context.getString(button.label)
    fun state(value: Int) = context.getString(R.string.widget_state, label, context.getString(value))
    fun state(on: Boolean?) = state(if (on == true) R.string.widget_on else R.string.widget_off)
    return when (button) {
        WidgetButton.PlayPause -> context.getString(if (content.playing) R.string.pause else R.string.play)

        WidgetButton.Next ->
            if (content.spoken) context.resources.skipForwardText() else context.getString(R.string.next)

        WidgetButton.Previous ->
            if (content.spoken) context.resources.skipBackText() else context.getString(R.string.previous)

        WidgetButton.UpNext -> if (content.spoken) context.getString(R.string.player_chapters) else label

        WidgetButton.PlayItem -> item?.let { context.getString(R.string.widget_play_item, it.title) } ?: label

        WidgetButton.Favourite -> state(content.favourite)

        WidgetButton.Shuffle -> state(content.shuffle)

        WidgetButton.Repeat -> state(
            when (content.repeat) {
                RepeatMode.All -> R.string.player_repeat_all
                RepeatMode.One -> R.string.player_repeat_one
                else -> R.string.off
            },
        )

        else -> label
    }
}

internal fun WidgetContent.summary(context: Context): String {
    if (resting) {
        val where = speaker.takeIf { signedIn }?.ifBlank { null } ?: context.getString(R.string.app_name)
        val why = failure
            ?: context.getString(if (signedIn) R.string.player_not_playing else R.string.sign_in)
        return "$where. $why"
    }
    val what = listOfNotNull(title, subtitle).joinToString(", ")
    if (speaker.isBlank()) return what
    val summary = if (playing) R.string.widget_summary_playing else R.string.widget_summary_paused
    val level = volume?.let { ". " + context.getString(R.string.player_volume_now, it) }.orEmpty()
    return context.getString(summary, what, speaker) + level
}

internal fun WidgetContent.restLine(context: Context): String = failure
    ?: context.getString(if (signedIn) R.string.widget_at_rest else R.string.sign_in)

@DrawableRes
internal fun WidgetButton.glyphFor(content: WidgetContent): Int = when {
    this == WidgetButton.PlayPause -> if (content.playing) R.drawable.ic_pause_slim else R.drawable.ic_play
    this == WidgetButton.Next && content.spoken -> R.drawable.ic_skip_forward
    this == WidgetButton.Previous && content.spoken -> R.drawable.ic_skip_back
    this == WidgetButton.UpNext && content.spoken -> R.drawable.ic_chapters
    this == WidgetButton.Favourite && content.favourite == true -> R.drawable.ic_favorite_filled
    this == WidgetButton.Repeat && content.repeat == RepeatMode.One -> R.drawable.ic_repeat_one
    else -> glyph
}

internal fun WidgetButton.isOff(content: WidgetContent): Boolean = when (this) {
    WidgetButton.Shuffle -> content.shuffle != true
    WidgetButton.Repeat -> content.repeat == RepeatMode.Off
    else -> false
}

internal fun WidgetButton.availableIn(content: WidgetContent): Boolean = when {
    !content.signedIn -> false
    content.title == null -> starts
    this == WidgetButton.Favourite -> content.favourite != null
    this == WidgetButton.Shuffle -> content.shuffle != null
    this == WidgetButton.Repeat -> content.repeat != null
    else -> true
}
