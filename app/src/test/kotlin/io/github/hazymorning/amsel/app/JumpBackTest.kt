package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.ui.model.ChapterUi
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JumpBackTest {
    private val chapters = listOf(0L, 600_000L, 1_200_000L, 1_800_000L).mapIndexed { i, start ->
        ChapterUi(i + 1, "Chapter ${i + 1}", start, start + 600_000, null)
    }
    private val book = NowPlayingUi(
        title = "The Long Road",
        artist = "",
        speaker = SpeakerUi(id = "kitchen", name = "Kitchen"),
        key = "library://audiobook/2",
        kind = MediaKind.Audiobook,
        durationMs = 2_400_000,
        positionMs = 1_000_000,
        chapters = chapters,
    )

    @Test fun `a tap far along the line can be taken back`() {
        assertEquals(Jump(1_000_000, 2_200_000, 4), book.jumpBy(PlayerControl.Seek(2_200_000), NOW))
    }

    @Test fun `a chapter step can be taken back`() {
        assertEquals(Jump(1_000_000, 1_200_000, 3), book.jumpBy(PlayerControl.Next, NOW))
        assertEquals(Jump(1_000_000, 600_000, 2), book.jumpBy(PlayerControl.Previous, NOW))
    }

    @Test fun `skips and short moves need nothing`() {
        assertNull(book.jumpBy(PlayerControl.SeekBack, NOW))
        assertNull(book.jumpBy(PlayerControl.SeekForward, NOW))
        assertNull(book.jumpBy(PlayerControl.Seek(1_040_000), NOW))
    }

    @Test fun `a book without chapters can take back its restart`() {
        assertEquals(Jump(1_000_000, 0, null), book.copy(chapters = emptyList()).jumpBy(PlayerControl.Previous, NOW))
    }

    @Test fun `a book without chapters steps to another item, music never jumps`() {
        assertNull(book.copy(chapters = emptyList()).jumpBy(PlayerControl.Next, NOW))
        assertNull(book.copy(chapters = emptyList(), positionMs = 2_000).jumpBy(PlayerControl.Previous, NOW))
        assertNull(book.copy(kind = MediaKind.Track).jumpBy(PlayerControl.Seek(2_200_000), NOW))
    }

    @Test fun `jumps in a row go back to where the first left from`() {
        val messages = MessageController(MutableStateFlow(true))
        val jumps = JumpUndo(messages) { chapter, positionMs -> "$chapter $positionMs" }
        val back = mutableListOf<Long>()
        jumps.offer(book.key, Jump(1_000_000, 2_200_000, 4)) { back += it }
        jumps.offer(book.key, Jump(2_200_000, 600_000, 2)) { back += it }
        val shown = messages.pending.value.single()
        assertEquals("2 600000", shown.arg)
        shown.action?.run?.invoke()
        assertEquals(listOf(1_000_000L), back)
        // Once its message is gone, a jump stands alone.
        messages.seen(shown)
        jumps.offer(book.key, Jump(600_000, 1_800_000, 4)) { back += it }
        messages.pending.value.single().action?.run?.invoke()
        assertEquals(listOf(1_000_000L, 600_000L), back)
    }

    private companion object {
        const val NOW = 5_000L
    }
}
