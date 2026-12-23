package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.components.ChapterProgress
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.chapterRows
import io.github.hazymorning.amsel.ui.components.numberLeadWidth
import io.github.hazymorning.amsel.ui.components.rememberListeningClock
import io.github.hazymorning.amsel.ui.components.sheetEdges
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.model.ChapterUi
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.positionAt
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun ChaptersSheetContent(state: NowPlayingUi, onPick: (ChapterUi) -> Unit) {
    val now by rememberListeningClock(state.isPlaying)
    val progress = remember(state) { ChapterProgress(state.chapters) { state.positionAt(now) } }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (progress.current - 2).coerceAtLeast(0))
    val end = if (state.chapters.isEmpty()) Space.SheetEdge else sheetEnd(RowLead.Glyph, twoLines = false)
    Column(Modifier.fillMaxWidth().padding(bottom = end)) {
        SheetHeader(stringResource(R.string.player_chapters))
        Spacer(Modifier.height(if (state.chapters.isEmpty()) Space.HeaderToContent else Space.HeaderToRows))
        if (state.chapters.isEmpty()) {
            val episode = state.kind == MediaKind.Episode
            AlignedText(
                stringResource(if (episode) R.string.player_no_chapters_episode else R.string.player_no_chapters_book),
                Modifier.padding(horizontal = Keyline.Margin),
                MaterialTheme.typography.bodyLarge,
            )
        } else {
            val numbers = numberLeadWidth(state.chapters.lastOrNull()?.number ?: 0)
            LazyColumn(Modifier.sheetEdges(list), state = list) {
                chapterRows(progress, state.isPlaying, numbers, onPick)
            }
        }
    }
}

@Composable
fun ChaptersRoute(onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    val now by graph.playing.nowPlaying.collectAsStateWithLifecycle()
    val np = now ?: return
    ChaptersSheetContent(np, onPick = { chapter ->
        graph.playback.control(PlayerControl.Seek(chapter.startMs))
        onClose()
    })
}
