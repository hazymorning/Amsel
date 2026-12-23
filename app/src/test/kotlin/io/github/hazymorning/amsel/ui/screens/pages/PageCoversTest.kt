package io.github.hazymorning.amsel.ui.screens.pages

import io.github.hazymorning.amsel.api.ImageUrls
import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

// The recorded Amsel Mix has no picture, as a dynamic smart playlist often has none.
@OptIn(ExperimentalCoroutinesApi::class)
class PageCoversTest {
    private val messages = MessageController(MutableStateFlow(true))
    private val drawn = UiMapper { ImageUrls(ServerAddress.parse("http://ma.local:8095") ?: error("address")) }
    private val playing = MutableStateFlow<String?>(null)
    private val songs = list("music_playlists_playlist_tracks")

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun reset() = Dispatchers.resetMain()

    @Test fun `a playlist without a picture wears the index's covers, also once the server answers`() = runTest {
        val source = FakePageSource().apply {
            rows.value = row(MIX, "playlist", "Amsel Mix").copy(albumCovers = listOf("i1", "i2", "i3", "i4"))
            item = one("music_playlists_get")
            tracks = songs
        }
        val art = watch(playlist(source)).value.playlist?.media?.art
        assertEquals(listOf("i1", "i2", "i3", "i4").map { "$IMAGES/$it" }, art?.quarters?.map { it.base })
    }

    @Test fun `one the index holds no covers for wears its first songs' album covers`() = runTest {
        val source = FakePageSource().apply {
            item = one("music_playlists_get")
            tracks = songs
        }
        val art = watch(playlist(source)).value.playlist?.media?.art
        val covers = songs.mapNotNull { it.album?.cover?.proxyId }.distinct().take(4)
        assertEquals(covers.map { "$IMAGES/$it" }, art?.quarters?.map { it.base })
    }

    @Test fun `an album without a picture wears its artist's from the index, also once the server answers`() = runTest {
        val source = FakePageSource().apply {
            rows.value = row(ALBUM, "album", "First Light").copy(albumCovers = listOf("aurora"))
            item = one("music_albums_get").copy(metadata = null, image = null)
            tracks = list("music_albums_album_tracks")
        }
        val state = watch(AlbumViewModel(ALBUM, source, drawn, playing, messages).state)
        assertEquals("$IMAGES/aurora", state.value.album?.media?.art?.base)
    }

    @Test fun `an artist's albums without a picture wear the index's covers`() = runTest {
        val bare = list("music_artists_artist_albums").map {
            if (it.uri == SECOND_WIND) it.copy(metadata = null, image = null) else it
        }
        val source = FakePageSource().apply {
            item = one("music_artists_get")
            albums = bare
            covers = mapOf(SECOND_WIND to listOf("aurora"))
        }
        val shown = watch(ArtistViewModel(ARTIST, source, drawn, playing, messages, flowOf(false)).state).value.albums
        assertEquals("$IMAGES/aurora", shown.single { it.key == SECOND_WIND }.art?.base)
        assertEquals(listOf(SECOND_WIND), source.askedCovers)
    }

    private fun TestScope.playlist(source: FakePageSource) = PlaylistViewModel(
        MIX,
        source,
        drawn,
        playing,
        MutableSharedFlow(),
        messages,
        UnconfinedTestDispatcher(testScheduler),
    ).state

    private companion object {
        const val IMAGES = "http://ma.local:8095/imageproxy"
        const val MIX = "library://playlist/9"
        const val SECOND_WIND = "library://album/3"
    }
}
