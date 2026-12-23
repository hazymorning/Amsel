package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.playback.ChapterNavigation
import io.github.hazymorning.amsel.playback.RemotePlayer
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.chapterAt
import io.github.hazymorning.amsel.ui.model.positionAt
import kotlin.math.abs

data class Jump(val fromMs: Long, val toMs: Long, val chapter: Int?)

/**
 * Only a jump further than a minute, to a chapter or a place on the line: tapped by mistake it would lose the place.
 * Null for a skip, music or a step to another item.
 */
fun NowPlayingUi.jumpBy(control: PlayerControl, nowMs: Long): Jump? {
    if (!spoken) return null
    val from = positionAt(nowMs)
    val to = when (control) {
        is PlayerControl.Seek -> control.positionMs

        PlayerControl.Next -> nextChapterStart(from)

        // Without chapters the server restarts the item, as it does for a song.
        PlayerControl.Previous ->
            ChapterNavigation.previousStart(chapterStarts, from, RemotePlayer.MA_RESTART_THRESHOLD_MS)
                ?: 0L.takeIf { !hasChapters && from > RemotePlayer.MA_RESTART_THRESHOLD_MS }

        else -> null
    } ?: return null
    return Jump(from, to, chapterAt(to)).takeIf { abs(to - from) > JUMP_BACK_MS }
}

/** Where Next leads within a book or an episode; null where it leads to the next item. */
fun NowPlayingUi.nextChapterStart(positionMs: Long): Long? = ChapterNavigation.nextStart(chapterStarts, positionMs)

private val NowPlayingUi.chapterStarts: List<Long> get() = if (hasChapters) chapters.map { it.startMs } else emptyList()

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
