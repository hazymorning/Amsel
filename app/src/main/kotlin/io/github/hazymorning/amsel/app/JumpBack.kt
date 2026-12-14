package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.R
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

        // Without chapters the server restarts the item, as it does for a song.
        PlayerControl.Previous -> ChapterNavigation.previousStart(starts, from, RemotePlayer.MA_RESTART_THRESHOLD_MS)
            ?: 0L.takeIf { starts.isEmpty() && from > RemotePlayer.MA_RESTART_THRESHOLD_MS }

        else -> null
    } ?: return null
    return Jump(from, to, chapterAt(to)).takeIf { abs(to - from) > JUMP_BACK_MS }
}

/** Offers to take a jump back; jumps in a row, while its message shows, go back to where the first left from. */
class JumpUndo(
    private val messages: MessageController,
    private val placeText: (chapter: Int?, positionMs: Long) -> String,
) {
    private var shown: ShownJump? = null

    fun offer(key: String?, jump: Jump, undo: (fromMs: Long) -> Unit) {
        val last = shown?.takeIf { it.key == key && it.message in messages.pending.value }
        last?.let { messages.seen(it.message) }
        val from = last?.fromMs ?: jump.fromMs
        val message = messages.showUndo(R.string.player_jumped, placeText(jump.chapter, jump.toMs)) { undo(from) }
        shown = ShownJump(key, from, message)
    }

    private class ShownJump(val key: String?, val fromMs: Long, val message: Message)
}

private const val JUMP_BACK_MS = 60_000L
