package io.github.hazymorning.amsel.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.SECOND_MS
import io.github.hazymorning.amsel.data.wholeSeconds
import io.github.hazymorning.amsel.playback.ChapterNavigation
import io.github.hazymorning.amsel.ui.model.ChapterUi
import io.github.hazymorning.amsel.ui.theme.tabular

@Composable
fun ChapterRow(
    chapter: ChapterUi,
    current: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
    leadWidth: Dp,
    left: Int?,
    heard: Boolean,
) {
    val type = MaterialTheme.typography
    val length = left?.let { stringResource(R.string.time_left, formatDuration(it)) }
        ?: formatDuration(chapter.durationSec)
    ListRow(
        title = chapterTitle(chapter),
        modifier = Modifier.then(if (current) Modifier.semantics { selected = true } else Modifier),
        lead = RowLead.Glyph,
        playing = playing,
        quiet = heard,
        onClick = onClick,
        leadWidth = leadWidth,
        leading = { TrackNumber(chapter.number, playing, onTitleLine = false) },
        trailing = {
            val style = type.bodyMedium.tabular()
            Text(
                length,
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.trimSideBearings(length, style),
            )
        },
    )
}

/** Null while nothing says how far the listener is: then no chapter is the current one. */
@Stable
class ChapterProgress(val chapters: List<ChapterUi>, private val positionMs: () -> Long?) {
    private val starts = chapters.map { it.startMs }

    val current: Int by derivedStateOf { positionMs()?.let { ChapterNavigation.indexAt(starts, it) } ?: -1 }

    val leftSec: Int? by derivedStateOf {
        val position = positionMs()
        if (position == null) null else chapters.getOrNull(current)?.let { (it.endMs - position).wholeSeconds() }
    }
}

fun LazyListScope.chapterRows(
    progress: ChapterProgress,
    playing: Boolean,
    leadWidth: Dp,
    onClick: (ChapterUi) -> Unit,
) {
    itemsIndexed(progress.chapters, key = { i, _ -> "chapter_$i" }, contentType = { _, _ -> "chapter" }) { i, chapter ->
        val current = i == progress.current
        ChapterRow(
            chapter,
            current = current,
            playing = current && playing,
            onClick = { onClick(chapter) },
            leadWidth = leadWidth,
            left = if (current) progress.leftSec else null,
            heard = i < progress.current,
        )
    }
}

@Composable
fun chapterTitle(chapter: ChapterUi): String =
    chapter.title.ifBlank { stringResource(R.string.chapter, chapter.number) }

@Composable
fun chapterLine(chapter: ChapterUi): String {
    val number = stringResource(R.string.chapter, chapter.number)
    return when {
        chapter.title.isBlank() -> number
        chapter.title.equals(number, ignoreCase = true) -> chapter.title
        else -> stringResource(R.string.spoken_chapter_titled, chapter.number, chapter.title)
    }
}

@Composable
fun rememberListeningClock(running: Boolean): State<Long> {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(running) {
        now.longValue = SystemClock.elapsedRealtime()
        while (running) {
            withInfiniteAnimationFrameMillis { }
            val at = SystemClock.elapsedRealtime()
            if (at / SECOND_MS != now.longValue / SECOND_MS) now.longValue = at
        }
    }
    return now
}
