package io.github.hazymorning.amsel.data.home

import androidx.room.Room
import io.github.hazymorning.amsel.api.FakeMaServer
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MaJson
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.api.fixture
import io.github.hazymorning.amsel.data.library.LibraryDb
import io.github.hazymorning.amsel.data.library.LibraryRepository
import io.github.hazymorning.amsel.data.library.fallbackCovers
import io.github.hazymorning.amsel.data.withRecordedServer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

// A guest on someone's song is no album artist, and a music service's playlist no library item, so the index
// holds neither.
@RunWith(RobolectricTestRunner::class)
class HomeCoversTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), LibraryDb::class.java)
        .allowMainThreadQueries().build()
    private val info =
        MaJson.decodeFromJsonElement(ServerInfo.serializer(), fixture("2.11", "server_info").getValue("response"))
    private val songs = FakeMaServer.recorded("2.11", "music_artists_artist_tracks")

    @After fun close() = db.close()

    @Test fun `a guest the index does not hold wears its songs' covers`() = withHome(GUEST) { sources, _ ->
        val guest = sources.load(SectionOption.Everything, 13, emptyList(), null).items.single { it.uri == GUEST }
        val tracks = MaJson.decodeFromJsonElement(ListSerializer(MediaItem.serializer()), songs.getValue("result"))
        assertEquals(fallbackCovers(emptyList(), tracks.take(5)), guest.covers)
        assertTrue(guest.covers.isNotEmpty())
    }

    @Test fun `the covers are asked once and kept`() = withHome(GUEST) { sources, fake ->
        val first = sources.load(SectionOption.Everything, 13, emptyList(), null)
        val again = sources.load(SectionOption.Everything, 13, emptyList(), first)
        assertEquals(first, again)
        assertEquals(1, fake.calls("music/artists/artist_tracks"))
    }

    @Test fun `a music service's artist is not asked`() = withHome(SERVICE) { sources, fake ->
        val items = sources.load(SectionOption.Everything, 13, emptyList(), null).items
        assertTrue(items.single().covers.isEmpty())
        assertEquals(0, fake.calls("music/artists/artist_albums") + fake.calls("music/artists/artist_tracks"))
    }

    @Test fun `a music service's playlist without a picture wears its first songs' album covers`() =
        withHome(MIX) { sources, fake ->
            val mix = sources.load(SectionOption.Everything, 13, emptyList(), null).items.single()
            val tracks = MaJson.decodeFromJsonElement(
                ListSerializer(MediaItem.serializer()),
                FakeMaServer.recorded("2.11", "music_playlists_playlist_tracks").getValue("result"),
            )
            assertEquals(tracks.mapNotNull { it.album?.cover?.proxyId }.distinct().take(4), mix.covers)
            assertEquals(4, mix.covers.size)
            assertEquals(1, fake.calls("music/playlists/playlist_tracks"))
        }

    @Test fun `a library playlist is left to the index`() = withHome(AMSEL_MIX) { sources, fake ->
        sources.load(SectionOption.Everything, 13, emptyList(), null)
        assertEquals(0, fake.calls("music/playlists/playlist_tracks"))
    }

    private fun withHome(vararg played: String, block: suspend (ServerSectionLoader, FakeMaServer) -> Unit) =
        withRecordedServer(
            "2.11",
            overrides = { command, _ ->
                when (command) {
                    "music/recently_played_items" -> listOf(FakeMaServer.result(JsonArray(played.map(::mapping))))
                    "music/artists/artist_albums" -> listOf(FakeMaServer.result(JsonArray(emptyList())))
                    "music/artists/artist_tracks" -> listOf(songs)
                    else -> null
                }
            },
        ) { api: MaApi, fake ->
            val library = LibraryRepository(db.dao(), api) { null }
            library.syncIfNeeded(info)
            block(ServerSectionLoader(api, { library }, { null }), fake)
        }

    // Recently played sends item mappings, here without a picture.
    private fun mapping(uri: String) = JsonObject(
        mapOf(
            "item_id" to JsonPrimitive(uri.substringAfterLast('/')),
            "provider" to JsonPrimitive(uri.substringBefore("://")),
            "name" to JsonPrimitive("Dune Drift"),
            "uri" to JsonPrimitive(uri),
            "media_type" to JsonPrimitive(uri.substringAfter("://").substringBefore('/')),
            "image" to JsonNull,
        ),
    )

    private fun FakeMaServer.calls(command: String) =
        received.count { it["command"]?.jsonPrimitive?.content == command }

    private companion object {
        const val GUEST = "library://artist/9"
        const val SERVICE = "spotify://artist/4Z8W4fKeB5YxbusRsdQVPb"
        const val MIX = "tidal--Hx7kQ2://playlist/mix_0042"
        const val AMSEL_MIX = "library://playlist/9"
    }
}
