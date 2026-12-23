package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.listening
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.AppSheet
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.ChapterProgress
import io.github.hazymorning.amsel.ui.components.ProgressLine
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.capToBaseline
import io.github.hazymorning.amsel.ui.components.centreOnGlyphs
import io.github.hazymorning.amsel.ui.components.chapterRows
import io.github.hazymorning.amsel.ui.components.click
import io.github.hazymorning.amsel.ui.components.leftText
import io.github.hazymorning.amsel.ui.components.lengthText
import io.github.hazymorning.amsel.ui.components.numberLeadWidth
import io.github.hazymorning.amsel.ui.components.rememberListeningClock
import io.github.hazymorning.amsel.ui.components.rowGlyphBottom
import io.github.hazymorning.amsel.ui.components.rowGlyphTop
import io.github.hazymorning.amsel.ui.model.ChapterUi
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.rememberRetry
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun AudiobookScreen(
    state: AudiobookUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onPlayChapter: (ChapterUi) -> Unit,
    onMore: (MediaUi) -> Unit,
    onOpenAuthor: (String) -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onRetry: () -> Unit,
) {
    if (state.showUnavailable) {
        PageUnavailable(MediaKind.Audiobook, R.string.pages_audiobook_unavailable, onBack, onRetry)
        return
    }
    val book = state.book
    val playing = state.playback?.isPlaying == true
    val now by rememberListeningClock(playing)
    val progress = remember(state) { ChapterProgress(state.chapters) { state.positionAt(now) } }
    val numbers = numberLeadWidth(state.chapters.lastOrNull()?.number ?: 0)
    PageScaffold(
        book?.media,
        onBack,
        bottom = Space.ListEnd - rowGlyphBottom(RowLead.Glyph, twoLines = false),
        onMore = onMore,
    ) {
        item(key = "title") {
            PageTitle(
                book?.media,
                onArtist = onOpenAuthor,
                meta = book?.narrator?.let { stringResource(R.string.pages_read_by, it) },
                hasMeta = book == null || book.narrator != null,
            )
        }
        item(key = "where") { BookProgress(state, now) }
        item(key = "actions") {
            val play = when {
                playing -> R.string.pause
                state.started -> R.string.resume
                else -> R.string.play
            }
            PageActions(
                playing = playing,
                onPlay = onResume,
                playLabel = stringResource(play),
                end = if (state.offersDownload) {
                    downloadGlyph(state.download, onDownload, onCancelDownload, onRemoveDownload)
                } else {
                    null
                },
                listInk = rowGlyphTop(RowLead.Glyph, twoLines = false),
            )
        }
        if (state.chaptersLoading) {
            trackRowBlocks(RowLead.Glyph, withSubtitle = false)
        } else {
            chapterRows(progress, playing, numbers, onPlayChapter)
        }
    }
}

@Composable
private fun BookProgress(state: AudiobookUiState, now: Long) {
    val book = state.book?.media ?: return
    val where = listening(book.durationSec, state.positionAt(now), book.fullyPlayed && state.playback == null)
    val type = MaterialTheme.typography.bodyMedium
    val text = when {
        where != null -> leftText(where.leftSec)
        book.fullyPlayed -> stringResource(R.string.pages_finished)
        book.durationSec != null -> lengthText(book.durationSec)
        else -> return
    }
    Column(
        Modifier.fillMaxWidth().wrapContentWidth().width(pageCover()).padding(top = Space.Group),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            style = type,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.capToBaseline(type).centreOnGlyphs(text, type),
        )
        if (where != null) ProgressLine({ where.share }, Modifier.padding(top = Space.Part))
    }
}

/** A play without a start item resumes where the user stopped. */
@Composable
fun AudiobookRoute(navigator: Navigator, key: String) {
    val graph = LocalContext.current.graph
    val actions = LocalAppActions.current
    val haptics = LocalHapticFeedback.current
    val vm = viewModel {
        AudiobookViewModel(key, graph.pageSource(), graph.mapper, graph.playing.nowPlaying, graph.downloading.of(key))
    }
    val state by vm.state.collectAsStateWithLifecycle()
    AudiobookScreen(
        state = state,
        onBack = { navigator.back() },
        onResume = { graph.playback.playOrPause(key, state.book?.media?.title) },
        onPlayChapter = { chapter ->
            haptics.click()
            val on = state.playback
            when {
                // Already on the speaker: a seek, so nothing restarts, then a play if it is paused.
                on != null -> {
                    graph.playback.control(PlayerControl.Seek(chapter.startMs))
                    if (!on.isPlaying) graph.playback.control(PlayerControl.PlayPause)
                }

                else -> graph.playback.play(
                    listOf(key),
                    startItem = chapter.position,
                    title = state.book?.media?.title,
                    startPositionMs = chapter.startMs,
                )
            }
        },
        onMore = { book -> actions.more(ActionTarget.Media(book)) },
        onOpenAuthor = { navigator.open(Route.Artist(it)) },
        onDownload = { state.book?.media?.let(actions::download) },
        onCancelDownload = { graph.downloading.remove(key) },
        onRemoveDownload = { state.book?.media?.let { actions.open(AppSheet.RemoveDownload(it)) } },
        onRetry = rememberRetry(vm::retry),
    )
}
