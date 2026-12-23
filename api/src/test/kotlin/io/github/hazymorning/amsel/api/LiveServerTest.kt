package io.github.hazymorning.amsel.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class LiveServerTest {
    @Test fun `a wrong password is refused`() = withLiveApi { _, client ->
        val id = client.server().serverId
        val signIn = MaAuth(OkHttpClient()).signIn(checkNotNull(liveServer), id, "amsel", "not-the-password", "Amsel")
        assertEquals(SignInResult.WrongPassword, signIn)
    }

    @Test fun `library, pages and search`() = withLiveApi { api, _ ->
        LibrarySort.entries.forEach { sort ->
            assertEquals("albums $sort", 4, api.libraryItems(MediaType.Album, sort).size)
        }
        assertEquals(3, api.allLibraryItems(MediaType.Artist, LibrarySort.AToZ).size)
        assertTrue(api.allLibraryItems(MediaType.Playlist, LibrarySort.AToZ).any { it.name == "Amsel Mix" })
        val album = api.libraryItems(MediaType.Album).first()
        assertTrue(api.albumTracks(album.itemId, album.provider).isNotEmpty())
        val artist = api.libraryItems(MediaType.Artist).first()
        assertTrue(api.artistAlbums(artist.itemId, artist.provider).isNotEmpty())
        assertTrue(api.artistTopTracks(artist.itemId, artist.provider).isNotEmpty())
        val playlists = api.allLibraryItems(MediaType.Playlist, LibrarySort.AToZ)
        val mix = playlists.first { it.name == "Amsel Mix" }
        assertTrue(api.playlistTracks(mix.itemId, mix.provider).items.isNotEmpty())
        assertEquals(8, playlists.count { it.isSmartPlaylist })
        assertTrue(!mix.isSmartPlaylist)
        LibrarySort.entries.forEach { sort ->
            assertTrue(api.libraryItems(MediaType.Radio, sort).all { it.mediaType == "radio" })
        }
        val results = api.search(album.name)
        assertTrue(results.albums.first().isLibraryItem)
        assertTrue(ImageUrls(checkNotNull(liveServer)).url(album.cover) != null)
    }

    // A library of local files offers no music service's rows, and a service that is not there lists nothing.
    @Test fun `music service rows`() = withLiveApi { api, _ ->
        assertTrue(api.recommendationRows().isEmpty())
        assertTrue(api.recommendationItems("amsel-no-such-service", "mixes").isEmpty())
    }

    @Test fun `recently played can be asked of one speaker`() = withLiveApi { api, _ ->
        val kitchen = api.fakeSpeakers().getValue("Kitchen")
        assertTrue(api.recentlyPlayed(13, queueId = "amsel-no-such-speaker").isEmpty())
        api.recentlyPlayed(13, queueId = kitchen)
    }

    @Test fun `play an album on a speaker, move it, change the volume`() = withLiveApi { api, _ ->
        val speakers = api.fakeSpeakers()
        val kitchen = speakers.getValue("Kitchen")
        val living = speakers.getValue("Living Room")
        val album = api.libraryItems(MediaType.Album).first()

        api.playMedia(kitchen, listOf(album.uri), QueueOption.Replace)
        val playing = waitFor { api.queue(kitchen)?.takeIf { it.isPlaying && it.currentItem != null } }
        assertTrue(playing.items > 0)

        api.transfer(kitchen, living)
        val moved = waitFor { api.queue(living)?.takeIf { it.items > 0 && it.currentItem != null } }
        assertEquals(playing.items, moved.items)

        api.setVolume(living, 25)
        waitFor { api.players().firstOrNull { it.playerId == living && it.volumeLevel == 25 } }
        // The server's step setting, else its ladder's 2 between 10 and 30.
        val louder = 25 + (api.volumeStep() ?: 2)
        api.volumeUp(living)
        waitFor { api.players().firstOrNull { it.playerId == living && it.volumeLevel == louder } }
        api.pause(living)
    }

    @Test fun `a speaker to let go that plays along with nobody is passed over, a leader out of reach refuses`() =
        withLiveApi { api, _ ->
            val speakers = api.fakeSpeakers()
            val kitchen = speakers.getValue("Kitchen")
            val living = speakers.getValue("Living Room")
            api.setMembers(kitchen, emptyList(), listOf(living, "no-such-speaker"))
            assertTrue(api.groups().isEmpty())

            val refused = assertThrows(MaCommandException::class.java) {
                runBlocking { api.setMembers("no-such-speaker", emptyList(), listOf(living)) }
            }
            assertTrue(refused.isSpeakerUnresponsive)
        }

    @Test fun `a group player made on the server is no group to let go, idle or playing`() = withLiveApi { api, _ ->
        val members = listOf("Kitchen", "Living Room").map(api.fakeSpeakers()::getValue)
        val created = api.client.call(
            "players/create_group_player",
            buildJsonObject {
                put("provider", "sync_group")
                put("name", "Downstairs")
                put("members", JsonArray(members.map(::JsonPrimitive)))
                put("dynamic", false)
            },
        )
        val group = checkNotNull(created.decodeOrNull(Player.serializer())).playerId
        try {
            waitFor { api.players().firstOrNull { it.playerId == group }?.takeIf { it.groupMembers.size == 2 } }
            assertTrue(api.groups().isEmpty())
            assertTrue(api.players().none { it.activeGroup != null })

            api.playMedia(group, listOf(api.libraryItems(MediaType.Album).first().uri))
            // Playing, one member is synced to the other, both with active_group set, which can come half a second later.
            waitFor {
                val playing = api.players()
                assertTrue(playing.associateBy { it.playerId }.syncGroups().isEmpty())
                val named = playing.filter { it.activeGroup == group }.map { it.playerId }.toSet()
                named.takeIf { it == members.toSet() && playing.any { player -> player.syncedTo != null } }
            }
        } finally {
            api.stop(group)
            api.client.call(
                "players/cmd/power",
                buildJsonObject {
                    put("player_id", group)
                    put("powered", false)
                },
            )
            api.client.call("players/remove_group_player", buildJsonObject { put("player_id", group) })
        }
    }

    @Test fun `an endless mix of an album replaces what plays and goes on without repeat`() = withLiveApi { api, _ ->
        val kitchen = api.fakeSpeakers().getValue("Kitchen")
        val albums = api.libraryItems(MediaType.Album)
        try {
            api.playMedia(kitchen, listOf(albums.first().uri))
            api.setRepeat(kitchen, RepeatMode.All)

            api.playEndlessMix(kitchen, albums.last().uri)
            val mix = waitFor { api.queue(kitchen)?.takeIf { it.isDynamic && it.isPlaying } }
            assertEquals(albums.last().name, mix.endlessMixOf)
            assertEquals(RepeatMode.Off, mix.repeatMode)
            assertTrue(mix.shuffleEnabled)

            val songs = api.albumTracks(albums.first().itemId, albums.first().provider).map { it.uri }
            api.playMedia(kitchen, songs.take(1), QueueOption.Next)
            waitFor { api.queued(kitchen).takeIf { songs.first() in it } }
            api.playMedia(kitchen, listOf(albums.first().uri), QueueOption.Add)
            // The album leaves the sources once all its songs are queued, so either may be seen.
            // See docs/API-NOTES.md, "Play next and Add to Up next in a mix".
            waitFor {
                api.queue(kitchen)?.takeIf { it.isDynamic && it.isPlaying }?.takeIf { now ->
                    now.sources.size == 2 || api.queued(kitchen).containsAll(songs)
                }
            }

            api.playEndlessMix(kitchen, albums.first().uri)
            waitFor { api.queue(kitchen)?.takeIf { it.endlessMixOf == albums.first().name } }

            api.playMedia(kitchen, listOf(albums.first().uri))
            val plain = waitFor { api.queue(kitchen)?.takeIf { !it.isDynamic } }
            assertEquals(null, plain.endlessMixOf)
        } finally {
            api.clearQueue(kitchen)
        }
    }

    @Test fun `a mix of nothing leaves the speaker with what it had`() = withLiveApi { api, _ ->
        val kitchen = api.fakeSpeakers().getValue("Kitchen")
        val empty = api.allLibraryItems(MediaType.Playlist, LibrarySort.AToZ).firstOrNull {
            !it.isPluginSmartPlaylist && api.playlistTracks(it.itemId, it.provider).items.isEmpty()
        }
        assumeTrue("every playlist of this server holds songs", empty != null)
        try {
            api.playMedia(kitchen, listOf(api.libraryItems(MediaType.Album).first().uri))
            val before = waitFor { api.queue(kitchen)?.takeIf { it.isPlaying && it.items > 0 } }

            assertThrows(NothingToMixException::class.java) { runBlocking { api.playEndlessMix(kitchen, empty!!.uri) } }
            val after = api.queue(kitchen)!!
            assertEquals(before.items, after.items)
            assertTrue(!after.isDynamic)
        } finally {
            api.clearQueue(kitchen)
        }
    }

    @Test fun `a music service's similar songs are its own, and they play`() = withLiveApi { api, _ ->
        val kitchen = api.fakeSpeakers().getValue("Kitchen")
        val seed = checkNotNull(api.itemByUri("test://track/0_0_0"))
        val songs = api.similarTracks(seed.itemId, seed.provider)
        assertEquals(SIMILAR_ITEMS, songs.size)
        assertTrue(songs.all { it.provider == "test" && it.mediaType == "track" })
        assertEquals(songs, (songs + seed).withoutSeed(seed))
        val two = songs.take(2).map { it.uri }
        try {
            api.playMedia(kitchen, two)
            waitFor { api.queue(kitchen)?.takeIf { it.isPlaying && it.currentItem != null } }
            assertEquals(two, api.queued(kitchen))
        } finally {
            api.clearQueue(kitchen)
        }
    }

    @Test fun `the library's artists and songs answer a list of similar ones`() = withLiveApi { api, _ ->
        val artist = api.libraryItems(MediaType.Artist).first()
        assertTrue(api.similarArtists(artist.itemId, artist.provider).all { it.mediaType == "artist" })
        val album = api.libraryItems(MediaType.Album).first()
        val song = api.albumTracks(album.itemId, album.provider).first()
        assertTrue(api.similarTracks(song.itemId, song.provider).all { it.mediaType == "track" })
    }

    @Test fun `similar ones of something the library does not hold are an error`() = withLiveApi { api, _ ->
        fun refused(ask: suspend () -> Unit) = assertThrows(MaCommandException::class.java) { runBlocking { ask() } }
        assertTrue(refused { api.similarTracks("999999", "library") }.isNotFound)
        assertTrue(refused { api.similarArtists("999999", "library") }.isNotFound)
    }

    private suspend fun MaApi.queued(queueId: String): List<String?> =
        queueItems(queueId, 0).items.map { it.mediaItem?.uri }

    private suspend fun MaApi.groups(): Map<String, Set<String>> = players().associateBy { it.playerId }.syncGroups()
}
