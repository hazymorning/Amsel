package io.github.hazymorning.amsel.ui.model

import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.api.RepeatMode

@Immutable
sealed interface PlayerControl {
    data object PlayPause : PlayerControl

    data object Previous : PlayerControl

    data object Next : PlayerControl

    data object SeekBack : PlayerControl

    data object SeekForward : PlayerControl

    /** Sent once, when the finger lifts from the seek bar. */
    data class Seek(val positionMs: Long) : PlayerControl

    data class SetShuffle(val on: Boolean) : PlayerControl

    data class SetRepeat(val mode: RepeatMode) : PlayerControl

    /** 0..100, sent while dragging so the speaker follows the finger. */
    data class SetVolume(val volume: Int) : PlayerControl
}

/** A sideways swipe repeats a skip; a book or an episode skips by seconds, as a chapter step would lose the place. */
fun sideSwipe(forward: Boolean, spoken: Boolean): PlayerControl = when {
    spoken -> if (forward) PlayerControl.SeekForward else PlayerControl.SeekBack
    else -> if (forward) PlayerControl.Next else PlayerControl.Previous
}

fun RepeatMode.next(): RepeatMode = when (this) {
    RepeatMode.Off -> RepeatMode.All
    RepeatMode.All -> RepeatMode.One
    RepeatMode.One -> RepeatMode.Off
}
