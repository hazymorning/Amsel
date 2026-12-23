package io.github.hazymorning.amsel.ui.screens.pages

import io.github.hazymorning.amsel.api.FakeMaServer
import io.github.hazymorning.amsel.api.ItemMapping
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.withFakeApi
import io.github.hazymorning.amsel.data.PageCache
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.TrackUi
import java.io.File
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PageSourceTest {
    @Test fun `albums run newest first, undated last, each once and never the page's own`() {
        fun album(id: Int, year: Int?) =
            MediaItem("$id", "library", "Album $id", "library://album/$id", "album", year = year)
        val albums = listOf(album(1, 2019), album(2, null), album(3, 2023), album(4, 2019), album(3, 2023))
        val shown = UiMapper { null }.newestFirst(albums, except = "library://album/4")
        assertEquals(listOf("Album 3", "Album 1", "Album 2"), shown.map { it.title })
        assertEquals(listOf("2023", "2019", null), shown.map { it.subtitle })
    }

    @Test fun `removing an unknown position changes nothing`() {
        val state = PlaylistUiState(rows = listOf(PlaylistRow(TrackUi("t", "T", "A"), position = 1)))
        assertSame(state, state.without(7))
    }

    @Test fun `album and artist headers keep the album artist as the link`() {
        val item = MediaItem(
            "4",
            "library",
            "First Light",
            "library://album/4",
            "album",
            year = 2021,
            artists = listOf(
                ItemMapping("Aurora Tone", "library://artist/3"),
                ItemMapping("Cirrus", "library://artist/5"),
            ),
        )
        val header = UiMapper { null }.albumHeader(item)
        assertEquals("Aurora Tone, Cirrus", header.media.subtitle)
        assertEquals("library://artist/3", header.media.artistKey)
        assertEquals(2021, header.year)
    }

    @Test fun `the server source asks by id and music service, slashes and all`() = withFakeApi("2.10", { command, _ ->
        when (command) {
            "music/item_by_uri" -> listOf(FakeMaServer.recorded("2.10", "music_item_by_uri"))
            "music/albums/album_tracks" -> listOf(FakeMaServer.recorded("2.10", "music_albums_album_tracks"))
            else -> listOf(FakeMaServer.result(null))
        }
    }) { api, fake ->
        // No server id: the memory keeps nothing.
        val memory = PageCache(File(checkNotNull(System.getProperty("java.io.tmpdir")))) { null }
        val source = ServerPageSource(api, { error("The library index is not needed here") }, memory, flowOf(true))
        val key = "filesystem_local--x://album/Aurora Tone/First Light (2021)"
        assertEquals("library://album/4", source.item(key)?.uri)
        assertEquals(3, source.albumTracks(key).size)
        val args = fake.args("music/albums/album_tracks")
        assertEquals("Aurora Tone/First Light (2021)", args.getValue("item_id").jsonPrimitive.content)
        assertEquals("filesystem_local--x", args.getValue("provider_instance_id_or_domain").jsonPrimitive.content)
    }
}
