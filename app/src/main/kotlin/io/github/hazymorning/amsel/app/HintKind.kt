package io.github.hazymorning.amsel.app

import androidx.annotation.StringRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.HINTS_ALL

/** [key] is stored: which hints are off, and how often one was passed up. */
enum class HintKind(val key: String, @StringRes val situation: Int, @StringRes val suggests: Int) {
    Liked("liked", R.string.hints_liked, R.string.hints_liked_offer),
    Headphones("headphones", R.string.hints_headphones, R.string.hints_to_phone),
    Away("away", R.string.hints_away, R.string.hints_to_phone),
    Home("home", R.string.hints_home, R.string.hints_home_offer),
    Silent("silent", R.string.hints_silent, R.string.hints_silent_offer),
    Ended("ended", R.string.hints_ended, R.string.hints_ended_offer),
    Sleep("sleep", R.string.hints_sleep, R.string.hints_sleep_offer),
    ;

    fun isOn(off: Set<String>): Boolean = HINTS_ALL !in off && key !in off

    companion object {
        /** Music at home is brought along only where the speakers there obey from away. */
        fun all(speakersFromAway: Boolean): List<HintKind> = if (speakersFromAway) entries else entries - Away
    }
}
