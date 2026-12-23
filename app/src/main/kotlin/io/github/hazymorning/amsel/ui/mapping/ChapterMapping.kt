package io.github.hazymorning.amsel.ui.mapping

import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.startItemFor
import io.github.hazymorning.amsel.data.SECOND_MS
import io.github.hazymorning.amsel.data.inMs
import io.github.hazymorning.amsel.ui.model.ChapterUi

/**
 * Each chapter names the start item that plays it: after a merge of chapter lists its own position may start another.
 */
fun chapterList(item: MediaItem): List<ChapterUi> {
    val sorted = item.chapters.sortedBy { it.start }
    val totalMs = item.duration?.takeIf { it > 0 }?.let { it * SECOND_MS }
    return sorted.mapIndexed { i, chapter ->
        val startMs = chapter.start.inMs()
        val nextMs = sorted.getOrNull(i + 1)?.start?.inMs()
        val endMs = chapter.end?.inMs()?.takeIf { it > startMs }
            ?: nextMs ?: totalMs ?: startMs
        ChapterUi(i + 1, chapter.name.trim(), startMs, endMs, item.startItemFor(chapter))
    }
}
