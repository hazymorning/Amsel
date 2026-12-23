package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import io.github.hazymorning.amsel.data.downloads.DownloadState
import io.github.hazymorning.amsel.sample.PagesSample
import io.github.hazymorning.amsel.sample.SpokenSample
import io.github.hazymorning.amsel.testing.ScreenshotTest
import io.github.hazymorning.amsel.testing.ShotVariant
import org.junit.Test

class PagesShots : ScreenshotTest() {
    @Test fun album() = snap("album") { Album() }

    @Test fun albumWide() = snap("album_wide", qualifiers = "w1280dp-h800dp") { Album() }

    @Test fun playlist() = snap("playlist") { Playlist() }

    @Test fun artistSimilar() = snap("artist_similar", before = { toTheEnd() }) {
        Artist()
    }

    @Test fun audiobookDownloading() = snap("audiobook_downloading", ShotVariant.entries) {
        val page = SpokenSample.audiobookPage
        AudiobookScreen(
            page.copy(download = DownloadState.Running(41, 100)),
            onBack = {},
            onResume = {},
            onPlayChapter = {},
            onMore = {},
            onOpenAuthor = {},
            onDownload = {},
            onCancelDownload = {},
            onRemoveDownload = {},
            onRetry = {},
        )
    }

    @Test fun podcastDownloads() = snap("podcast_downloads") {
        val episodes = SpokenSample.podcastPage.episodes
        PodcastScreen(
            SpokenSample.podcastPage,
            downloads = mapOf(
                episodes[0].media.key to DownloadState.Done,
                episodes[1].media.key to DownloadState.Running(62, 100),
            ),
            onBack = {},
            onPlayEpisode = {},
            onMore = {},
            onMoreEpisode = {},
            onLoadMore = {},
            onRetryMore = {},
            onRetry = {},
        )
    }

    private fun SemanticsNodeInteractionsProvider.toTheEnd() = repeat(8) {
        onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 400) }
    }
}

@Composable
private fun Album() = AlbumScreen(
    PagesSample.album,
    onBack = {},
    onPlay = {},
    onPlayTrack = {},
    onMore = {},
    onMoreTrack = {},
    onOpen = {},
    onOpenArtist = {},
    onRetry = {},
)

@Composable
private fun Playlist() = PlaylistScreen(
    PagesSample.playlist,
    onBack = {},
    onPlay = {},
    onPlayRow = {},
    onMore = {},
    onMoreRow = {},
    onRetry = {},
)

@Composable
private fun Artist() = ArtistScreen(
    PagesSample.artist,
    onBack = {},
    onPlay = {},
    onPlayTrack = {},
    onMore = {},
    onMoreTrack = {},
    onOpen = {},
    onRetry = {},
)
