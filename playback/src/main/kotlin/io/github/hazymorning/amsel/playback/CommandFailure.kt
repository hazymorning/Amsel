package io.github.hazymorning.amsel.playback

import androidx.annotation.StringRes
import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.NothingToMixException
import io.github.hazymorning.amsel.data.AwayFromHomeException
import io.github.hazymorning.amsel.data.StorageFullException

class CommandFailure(val playerId: String, val error: MaException, val play: Boolean = false, retry: (() -> Unit)?) {
    /** Null where a retry would fail the same way. */
    val retry: (() -> Unit)? = retry.takeUnless { error is AwayFromHomeException || error is NothingToMixException }

    /** May hold the speaker's name as `%1$s`. */
    @get:StringRes
    val text: Int get() = failureText(error, play)
}

/** [play] for a `play_media` that did not start. */
@StringRes
fun failureText(error: MaException, play: Boolean = false): Int = when {
    error is PhoneNotReadyException && error.refused -> R.string.error_phone_refused
    error is PhoneNotReadyException -> R.string.error_phone_not_ready
    error is AwayFromHomeException -> R.string.error_away_from_home
    error is NothingToMixException -> R.string.error_nothing_to_mix
    error is StorageFullException -> R.string.error_storage_full
    error !is MaCommandException -> R.string.error_not_connected
    error.isSpeakerUnresponsive -> R.string.error_speaker_unavailable
    error.isPermissionError -> R.string.error_not_allowed
    error.isBusy -> R.string.error_speaker_busy
    error.isNotFound -> R.string.error_not_found
    play -> R.string.error_play_failed
    else -> R.string.error_generic
}

/** [refused]: the server turned it away (unpaired, not authorized, an incompatible protocol). */
class PhoneNotReadyException(val refused: Boolean = false) : MaException("This phone has not joined the server")
