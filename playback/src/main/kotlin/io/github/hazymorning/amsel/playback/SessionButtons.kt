package io.github.hazymorning.amsel.playback

import android.content.Context
import android.content.res.Resources
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import io.github.hazymorning.amsel.data.wholeSeconds

fun Resources.skipBackText(): String = secondsText(R.plurals.back_seconds, SKIP_BACK_MS)

fun Resources.skipForwardText(): String = secondsText(R.plurals.forward_seconds, SKIP_FORWARD_MS)

private fun Resources.secondsText(plural: Int, ms: Long): String {
    val seconds = ms.wholeSeconds()
    return getQuantityString(plural, seconds, seconds)
}

@OptIn(UnstableApi::class)
internal fun Context.heartButton(liked: Boolean): CommandButton =
    CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
        .setSessionCommand(BrowseTree.HEART)
        .setDisplayName(getString(if (liked) R.string.session_unlike else R.string.session_like))
        .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
        .build()

/** Seconds beside Play, where a thumb on the lock screen goes: a chapter step there loses the place. */
@OptIn(UnstableApi::class)
internal fun Context.spokenButtons(): List<CommandButton> = listOf(
    playerButton(CommandButton.ICON_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS, getString(R.string.session_previous))
        .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW),
    playerButton(CommandButton.ICON_SKIP_BACK_15, Player.COMMAND_SEEK_BACK, resources.skipBackText())
        .setSlots(CommandButton.SLOT_BACK),
    playerButton(CommandButton.ICON_SKIP_FORWARD_30, Player.COMMAND_SEEK_FORWARD, resources.skipForwardText())
        .setSlots(CommandButton.SLOT_FORWARD),
    playerButton(CommandButton.ICON_NEXT, Player.COMMAND_SEEK_TO_NEXT, getString(R.string.session_next))
        .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW),
).map { it.build() }

@OptIn(UnstableApi::class)
private fun playerButton(icon: Int, command: Int, name: String): CommandButton.Builder =
    CommandButton.Builder(icon).setPlayerCommand(command).setDisplayName(name)
