package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.playback.ChapterNavigation
import io.github.hazymorning.amsel.playback.RemotePlayer
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.chapterAt
import io.github.hazymorning.amsel.ui.model.positionAt
import kotlin.math.abs

/** A jump through a book or an episode: where it leaves from, where it lands and the chapter there. */
data class Jump(val fromMs: Long, val toMs: Long, val chapter: Int?)

/**
 * The jump [control] makes through the book or episode shown, when it goes further than a minute: a chapter or
 * a place on the line tapped by mistake would lose the place. Null for a skip, music or a step to another item.
 */
fun NowPlayingUi.jumpBy(control: PlayerControl, nowMs: Long): Jump? {
    if (!spoken) return null
    val from = positionAt(nowMs)
    val starts = chapters.map { it.startMs }.takeIf { hasChapters }.orEmpty()
    val to = when (control) {
        is PlayerControl.Seek -> control.positionMs
        PlayerControl.Next -> ChapterNavigation.nextStart(starts, from)
        PlayerControl.Previous -> ChapterNavigation.previousStart(starts, from, RemotePlayer.MA_RESTART_THRESHOLD_MS)
        else -> null
    } ?: return null
    return Jump(from, to, chapterAt(to)).takeIf { abs(to - from) > JUMP_BACK_MS }
}

private const val JUMP_BACK_MS = 60_000L
