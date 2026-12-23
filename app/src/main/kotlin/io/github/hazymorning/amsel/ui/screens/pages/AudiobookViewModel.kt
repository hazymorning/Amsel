package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.app.ItemDownloadState
import io.github.hazymorning.amsel.app.art
import io.github.hazymorning.amsel.app.chapterList
import io.github.hazymorning.amsel.data.CachedPage
import io.github.hazymorning.amsel.data.downloads.DownloadManifest
import io.github.hazymorning.amsel.data.downloads.DownloadState
import io.github.hazymorning.amsel.ui.WhileShown
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.mapping.chapterList
import io.github.hazymorning.amsel.ui.model.ChapterUi
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.positionAt
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Offline, a downloaded book shows from its [download]. */
class AudiobookViewModel(
    private val key: String,
    private val source: PageSource,
    private val mapper: UiMapper,
    playing: Flow<NowPlayingUi?>,
    download: Flow<ItemDownloadState>,
) : ViewModel() {
    private val page = MutableStateFlow(AudiobookUiState(loading = true))
    private val loader = PageLoader(viewModelScope, source) { load() }
    private val onSpeaker = playing.map { now -> now?.takeIf { it.key == key } }.distinctUntilChanged()

    val state: StateFlow<AudiobookUiState> =
        combine(page, source.row(key), onSpeaker, download) { page, row, playback, download ->
            val manifest = download.manifest
            val book = page.book ?: row?.let(mapper::audiobookHeader) ?: manifest?.let { header(it, download.cover) }
            page.copy(
                book = book?.copy(media = mapper.following(row, book.media)),
                chapters = page.chapters.ifEmpty { manifest?.chapterList().orEmpty() },
                playback = playback,
                download = download.state,
            )
        }.stateIn(viewModelScope, WhileShown, page.value)

    init {
        loader.load()
        // A book the index does not hold has no row to follow, so marks and plays come from here.
        viewModelScope.launch {
            source.progress.filter { it.uri == key }.collect { update ->
                page.update { it.copy(book = it.book?.copy(media = it.book.media.with(update))) }
            }
        }
    }

    fun retry() = loader.load()

    private fun header(manifest: DownloadManifest, cover: File?) = AudiobookUi(
        MediaUi(
            key,
            MediaKind.Audiobook,
            manifest.title,
            subtitle = manifest.author,
            art = cover?.art(),
            durationSec = manifest.durationSec.toInt().takeIf { it > 0 },
            downloadable = true,
        ),
    )

    private suspend fun PageLoad.load() {
        page.update { it.copy(loading = true, unavailable = false) }
        val item = ask { source.item(key) }
        if (first) source.shown(key)?.let { last -> page.update { it.from(last) } }
        val book = item.await()
        page.update {
            it.copy(
                book = book?.let(mapper::audiobookHeader) ?: it.book,
                chapters = book?.let(::chapterList) ?: it.chapters,
                loading = false,
                unavailable = book == null,
            )
        }
        if (book != null) source.keep(key, CachedPage(book))
    }

    private fun AudiobookUiState.from(last: CachedPage) = copy(
        book = book ?: mapper.audiobookHeader(last.item),
        chapters = chapters.ifEmpty { chapterList(last.item) },
    )
}

@Immutable
data class AudiobookUi(val media: MediaUi, val narrator: String? = null)

@Immutable
data class AudiobookUiState(
    val book: AudiobookUi? = null,
    val chapters: List<ChapterUi> = emptyList(),
    /** While the speaker plays this book. */
    val playback: NowPlayingUi? = null,
    val loading: Boolean = false,
    val unavailable: Boolean = false,
    val download: DownloadState? = null,
) {
    val offersDownload: Boolean = download != null || book?.media?.downloadable == true

    // A fully downloaded book still plays, so it is never shown as unavailable.
    val showUnavailable: Boolean = unavailable && chapters.isEmpty() && download != DownloadState.Done

    val chaptersLoading: Boolean = chapters.isEmpty() && loading

    val started: Boolean =
        playback != null || (book != null && !book.media.fullyPlayed && (book.media.resumeMs ?: 0) > 0)

    fun positionAt(nowMs: Long): Long? = playback?.positionAt(nowMs) ?: book?.media?.resumeMs.takeIf { started }
}
