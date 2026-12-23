package io.github.hazymorning.amsel.playback

import android.provider.MediaStore
import androidx.media3.common.C
import io.github.hazymorning.amsel.api.FakeMaServer
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.SearchResults
import io.github.hazymorning.amsel.api.fixture
import io.github.hazymorning.amsel.api.withFakeApi
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    private val book =
        fixture("2.11", "music_audiobooks_library_items__in_progress")
            .getValue("response").jsonObject.getValue("result").jsonArray[0]

    private val askedCovers = mutableListOf<List<String>>()

    private fun answer(command: String): JsonObject = when (command) {
        "music/in_progress_items" -> FakeMaServer.recorded("2.11", "music_in_progress_items")

        "music/artists/library_items" -> {
            val recorded = FakeMaServer.recorded("2.11", "music_artists_library_items")
            val artists = recorded.getValue("result").jsonArray.map { artist ->
                val obj = artist.jsonObject
                if (obj.getValue("uri").jsonPrimitive.content != AURORA) return@map artist
                JsonObject(obj + ("metadata" to JsonObject(obj.getValue("metadata").jsonObject - "images")))
            }
            JsonObject(recorded + ("result" to JsonArray(artists)))
        }

        "music/recently_played_items" -> FakeMaServer.result(
            JsonArray(
                listOf(
                    played(AURORA, "Aurora Tone", "artist"),
                    played("library://artist/1", "Cirrus", "artist", image = "own"),
                    played(MIX, "Amsel Mix", "playlist"),
                ),
            ),
        )

        "music/item_by_uri" -> FakeMaServer.result(book)

        "music/podcasts/podcast_episodes" -> FakeMaServer.recorded(
            "2.11",
            "music_podcasts_podcast_episodes__in_progress",
        )

        else -> FakeMaServer.result(null)
    }

    private fun withCatalog(block: suspend (DataCatalog) -> Unit) =
        withFakeApi("2.11", { command, _ -> listOf(answer(command)) }) { api, _ ->
            val covers = { uris: List<String> ->
                askedCovers += uris
                mapOf(AURORA to "c0ffee", MIX to "m1x").filterKeys { it in uris }
            }
            block(DataCatalog(api, wake = {}, indexed = { it == MediaType.Audiobook }, covers = covers))
        }

    @Test fun aBookInProgressComesWithHowFarItIs() = withCatalog { catalog ->
        val book = catalog.inProgress(10).single()
        assertEquals("library://audiobook/2", book.uri)
        assertEquals("audiobook", book.mediaType)
        assertFalse(book.browsable)
        assertEquals(102.0 / 270, requireNotNull(book.played), 0.001)
        assertFalse(book.finished)
    }

    @Test fun aPodcastOpensOnItsEpisodesNewestFirst() = withCatalog { catalog ->
        val episodes = catalog.children("library://podcast/1", 0, 50)
        assertEquals(listOf("Episode 3: Tides", "Episode 2: Tides", "Episode 1: Tides"), episodes.map { it.title })
        assertTrue(episodes.none { it.browsable })
        assertEquals(43.0 / 75, requireNotNull(episodes.first().played), 0.001)
        assertEquals("Harbour Talk", episodes.first().subtitle)
    }

    @Test fun onlyTheKindsTheIndexHoldsAreOffered() = withCatalog { catalog ->
        assertTrue(catalog.holds("audiobook"))
        assertFalse(catalog.holds("podcast"))
        assertFalse(catalog.holds("genre"))
    }

    @Test fun anArtistWithoutAPictureShowsItsNewestAlbumsCoverFromTheIndex() = withCatalog { catalog ->
        val artists = catalog.library("artist", 0, 50).associateBy { it.uri }
        assertEquals("c0ffee", artists.getValue(AURORA).cover?.proxyId)
        assertTrue(artists.values.all { it.cover?.proxyId != null })
        assertEquals(listOf(listOf(AURORA)), askedCovers)
    }

    @Test fun recentlyPlayedItemsWithoutAPictureShowACoverFromTheIndex() = withCatalog { catalog ->
        val (aurora, cirrus, mix) = catalog.recent(10)
        assertEquals("c0ffee", aurora.cover?.proxyId)
        assertEquals("own", cirrus.cover?.proxyId)
        assertEquals("m1x", mix.cover?.proxyId)
        assertEquals(listOf(listOf(AURORA, MIX)), askedCovers)
    }

    @Test fun aSpokenNameFindsWhatIsNamedSoBeforeTheClosestSong() {
        fun item(name: String, type: String) = MediaItem(name, "library", name, "library://$type/$name", type)
        val results = SearchResults(
            artists = listOf(item("Queens of the Stone Age", "artist"), item("Queen", "artist")),
            tracks = listOf(item("Killer Queen", "track"), item("Queen", "track")),
        )
        assertEquals("library://artist/Queen", bestMatch("queen ", null, results)?.uri)
        assertEquals(
            "library://track/Queen",
            bestMatch("queen", MediaStore.Audio.Media.ENTRY_CONTENT_TYPE, results)?.uri,
        )
        assertEquals("library://track/Killer Queen", bestMatch("quen", null, results)?.uri)
        assertEquals(null, bestMatch("queen", MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE, results))
    }

    @Test fun aPlayStartsAtTheChosenItem() {
        val album = "library://album/1"
        val tracks = listOf("library://track/1", "library://track/2")
        assertEquals(
            PlayRequest("car", listOf(album), startItem = "library://track/2"),
            BrowseIds.toPlayRequest("car", tracks.map { BrowseIds.track(album, it) }, 1),
        )
        assertEquals(PlayRequest("car", listOf("library://track/2")), BrowseIds.toPlayRequest("car", tracks, 1))
        assertEquals(PlayRequest("car", tracks), BrowseIds.toPlayRequest("car", tracks, C.INDEX_UNSET))
        assertEquals(null, BrowseIds.toPlayRequest("car", listOf(""), 0))
    }

    private fun played(uri: String, name: String, type: String, image: String? = null) = buildJsonObject {
        put("item_id", uri.substringAfterLast('/'))
        put("provider", "library")
        put("name", name)
        put("uri", uri)
        put("media_type", type)
        if (image != null) {
            put(
                "image",
                buildJsonObject {
                    put("type", "thumb")
                    put("proxy_id", image)
                },
            )
        }
    }

    private companion object {
        const val AURORA = "library://artist/3"
        const val MIX = "library://playlist/9"
    }
}
