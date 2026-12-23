package io.github.hazymorning.amsel.widget

import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.data.SECOND_MS
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import kotlin.math.abs
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class WidgetContent(
    val signedIn: Boolean = true,
    val speakerId: String? = null,
    val speaker: String = "",
    val volume: Int? = null,
    val phone: Boolean = false,
    val title: String? = null,
    val subtitle: String? = null,
    val art: String? = null,
    val artLarge: String? = null,
    val playing: Boolean = false,
    val spoken: Boolean = false,
    val failure: String? = null,
    val key: String? = null,
    val favourite: Boolean? = null,
    val shuffle: Boolean? = null,
    val repeat: RepeatMode? = null,
    val durationMs: Long = 0,
    /** For a Chronometer: a song's virtual start, or a book's or an episode's end at its speed. */
    val clockMs: Long? = null,
    val restMs: Long? = null,
) {
    val hasTime: Boolean get() = signedIn && title != null && durationMs > 0 && (clockMs != null || restMs != null)

    val resting: Boolean get() = !signedIn || title == null

    fun atRest(): WidgetContent = copy(playing = false, failure = null, clockMs = null, restMs = null)

    fun asPlaying(title: String): WidgetContent = if (!resting) {
        this
    } else {
        copy(signedIn = true, title = title, favourite = false, shuffle = false, repeat = RepeatMode.Off)
    }

    fun opensNowPlaying(followsAmsel: Boolean, amsels: String?): Boolean =
        playing && (followsAmsel || speakerId == amsels)
}

const val COVER_PX = 128

const val ART_PX = 512

/** Without [current] the last known state shows as not playing and without a position: it may be stale. */
fun widgetContent(
    speaker: SpeakerUi,
    name: String,
    nowPlaying: NowPlayingUi?,
    session: SessionState,
    canWrite: Boolean,
    current: Boolean,
): WidgetContent {
    val signedIn = session != SessionState.NeedsSetup && session != SessionState.Unsupported
    val connected = signedIn && current
    val label = if (speaker.others > 0) "$name +${speaker.others}" else name
    val runs = connected && nowPlaying?.runs == true
    val music = nowPlaying?.takeIf { it.canShuffle && !it.spoken && it.durationMs > 0 }
    return WidgetContent(
        signedIn = signedIn,
        speakerId = speaker.id,
        speaker = label,
        volume = (nowPlaying?.volume ?: speaker.volume).takeUnless { speaker.isPhone },
        phone = speaker.isPhone,
        title = nowPlaying?.title?.ifBlank { null },
        subtitle = nowPlaying?.let { np -> np.artist.ifBlank { np.album.orEmpty() }.ifBlank { null } },
        art = nowPlaying?.art?.sized(COVER_PX),
        artLarge = nowPlaying?.art?.sized(ART_PX),
        playing = connected && nowPlaying?.isPlaying == true,
        spoken = nowPlaying?.spoken == true,
        key = nowPlaying?.key,
        favourite = nowPlaying?.heart(canWrite),
        shuffle = music?.shuffle,
        repeat = music?.repeat,
        durationMs = nowPlaying?.durationMs?.coerceAtLeast(0) ?: 0,
        clockMs = nowPlaying?.takeIf { runs && it.durationMs > 0 }?.let { np ->
            if (np.spoken) {
                np.positionAtMs + ((np.durationMs - np.positionMs) / np.pace).toLong()
            } else {
                np.positionAtMs - np.positionMs
            }.let(::toSecond)
        },
        restMs = nowPlaying?.takeIf { connected && !runs && it.durationMs > 0 }?.let { np ->
            if (np.spoken) ((np.durationMs - np.positionMs) / np.pace).toLong() else np.positionMs
        },
    )
}

private val NowPlayingUi.pace: Double get() = speed.toDouble().takeIf { it > 0 } ?: 1.0

private fun toSecond(atMs: Long): Long = Math.floorDiv(atMs + SECOND_MS / 2, SECOND_MS) * SECOND_MS

/** Position reports jitter, and each change redraws the widgets. */
internal fun steadyClocks(
    contents: Map<String, WidgetContent>,
    shown: Map<String, WidgetContent>?,
): Map<String, WidgetContent> = contents.mapValues { (key, content) ->
    val before = shown?.get(key)?.clockMs
    val now = content.clockMs
    val jitter = before != null && now != null && abs(before - now) <= CLOCK_SLACK_MS
    if (jitter) content.copy(clockMs = before) else content
}

private const val CLOCK_SLACK_MS = 1_500L
