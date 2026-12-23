package io.github.hazymorning.amsel.ui.mapping

import io.github.hazymorning.amsel.api.AUDIOBOOKSHELF
import io.github.hazymorning.amsel.api.ImageUrls
import io.github.hazymorning.amsel.api.MaJson
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaItemImage
import io.github.hazymorning.amsel.api.Player
import io.github.hazymorning.amsel.api.PlayerMedia
import io.github.hazymorning.amsel.api.PlayerQueue
import io.github.hazymorning.amsel.api.ProviderMapping
import io.github.hazymorning.amsel.api.QueueItem
import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.api.decodeList
import io.github.hazymorning.amsel.api.fixture
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.data.PositionAnchor
import io.github.hazymorning.amsel.data.QueueState
import io.github.hazymorning.amsel.data.home.HomeItem
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.playback.snapshotOf
import io.github.hazymorning.amsel.ui.model.ItemAction
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.mediaActions
import io.github.hazymorning.amsel.ui.screens.player.moreTarget
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiMapperTest {
    private val address = ServerAddress.parse("http://ma.local:8095") ?: error("address")
    private val mapper = UiMapper { ImageUrls(address) }

    private fun result(version: String, name: String): JsonElement =
        fixture(version, name).getValue("response").jsonObject.getValue("result")

    @Test fun `a radio station is a radio with its artwork and no subtitle`() = listOf("2.10", "2.11").forEach { v ->
        val items = MaJson.decodeFromJsonElement(
            ListSerializer(MediaItem.serializer()),
            result(v, "music_radios_library_items"),
        )
        val station = mapper.media(items.single())
        assertEquals(MediaKind.Radio, station.kind)
        assertEquals("Amsel Test Radio", station.title)
        assertNull(station.subtitle)
        assertNotNull(station.art)
    }

    @Test fun `a playing radio station shows in Now Playing without a duration`() = listOf(
        "2.10",
        "2.11",
    ).forEach { v ->
        val queue = MaJson.decodeFromJsonElement(PlayerQueue.serializer(), result(v, "player_queues_get__radio"))
        val track = mapper.track(queue.currentItem?.mediaItem ?: error("no item"))
        assertEquals("Amsel Test Radio", track.title)
        assertEquals("", track.artist)
    }

    @Test fun `a book on Home shows where the person stands`() {
        val book =
            HomeItem("library://audiobook/2", "audiobook", "The Lantern Road", durationSec = 270, resumeMs = 90_000)
        val shown = mapper.media(book)
        assertEquals(1f / 3, shown.listened!!.share, 0.001f)
        assertEquals(180, shown.listened!!.leftSec)
        assertNull(mapper.media(book.copy(fullyPlayed = true)).listened)
        assertNull(mapper.media(book.copy(resumeMs = null)).listened)
        // A card shows the length of a book not begun; an album's is no one's concern there.
        assertEquals(270, mapper.media(book.copy(resumeMs = null)).durationSec)
        assertNull(mapper.media(HomeItem("library://album/2", "album", "Lanterns", durationSec = 2400)).durationSec)
    }

    @Test fun `books, podcasts and episodes are their own kinds, never albums`() = listOf("2.10", "2.11").forEach { v ->
        fun items(name: String) = MaJson.decodeFromJsonElement(ListSerializer(MediaItem.serializer()), result(v, name))
        val book = mapper.media(items("music_audiobooks_library_items").first())
        assertEquals(MediaKind.Audiobook, book.kind)
        assertEquals("Ada Quill", book.subtitle)
        assertEquals(MediaKind.Podcast, mapper.media(items("music_podcasts_library_items").single()).kind)
        val episode = mapper.media(items("music_podcasts_podcast_episodes").first())
        assertEquals(MediaKind.Episode, episode.kind)
        assertEquals("Harbour Talk", episode.subtitle)
        assertEquals(MediaKind.Audiobook, mapper.media(items("music_in_progress_items").single()).kind)
    }

    @Test fun `an episode without a picture of its own wears its podcast's, nested whole in it`() {
        val recorded = result("2.11", "music_podcasts_podcast_episodes").jsonArray.first().jsonObject
        val podcast = recorded.getValue("podcast").jsonObject
        val thumb = buildJsonObject {
            putJsonArray("images") {
                add(
                    buildJsonObject {
                        put("type", "thumb")
                        put("proxy_id", "harbour")
                    },
                )
            }
        }
        val pictured = JsonObject(recorded + ("podcast" to JsonObject(podcast + ("metadata" to thumb))))
        val episode = MaJson.decodeFromJsonElement(MediaItem.serializer(), pictured)
        assertNull(episode.metadata?.images)
        assertEquals("http://ma.local:8095/imageproxy/harbour", mapper.media(episode).art?.base)
    }

    @Test fun `an artist without a picture wears four album covers two by two, or the first alone`() {
        val url = { proxyId: String -> "http://ma.local:8095/imageproxy/$proxyId" }
        val home = HomeItem("library://artist/3", "artist", "Aurora Tone", covers = listOf("c4", "c3", "c2", "c1"))
        val four = mapper.media(home).art
        assertEquals(url("c4"), four?.base)
        assertEquals(listOf("c4", "c3", "c2", "c1").map(url), four?.quarters?.map { it.base })
        val row = LibraryItemEntity(
            uri = home.uri,
            mediaType = "artist",
            name = home.name,
            sortName = "aurora tone",
            subtitle = null,
            imageProxyId = null,
            year = null,
            favorite = false,
            addedRank = 0,
            playedRank = null,
            isEditable = false,
            artistUri = null,
            albumCovers = listOf("c4", "c3", "c2", "c1"),
        )
        assertEquals(four, mapper.media(row).art)

        val two = mapper.media(home.copy(covers = listOf("c2", "c1"))).art
        assertEquals(url("c2"), two?.base)
        assertEquals(emptyList<Any>(), two?.quarters)
        val own = mapper.media(home.copy(image = MediaItemImage(proxyId = "own"))).art
        assertEquals(url("own"), own?.base)
        assertEquals(emptyList<Any>(), own?.quarters)
        assertEquals(url("own"), mapper.media(row.copy(imageProxyId = "own")).art?.base)
    }

    private fun queue(version: String, name: String): PlayerQueue =
        MaJson.decodeFromJsonElement(PlayerQueue.serializer(), result(version, name))

    private val speaker = SpeakerUi("player", "Kitchen")

    private fun snapshot(queue: PlayerQueue, player: Player = Player("player")) =
        snapshotOf(player, QueueState(queue, PositionAnchor(0.0, 0)), null, false, null, nowMs = 0)

    private fun nowPlaying(queue: PlayerQueue, player: Player = Player("player")) =
        mapper.nowPlaying(player, queue, snapshot(queue, player), speaker) ?: error("nothing playing")

    @Test fun `Now Playing knows which song or station plays, for its sheet`() = listOf("2.10", "2.11").forEach { v ->
        val song = queue(v, "player_queues_get__playing")
        val playing = nowPlaying(song)
        assertEquals(MediaKind.Track, playing.kind)
        assertEquals(song.currentItem?.mediaItem?.uri, playing.key)

        val radio = queue(v, "player_queues_get__radio")
        val station = nowPlaying(radio)
        assertEquals(MediaKind.Radio, station.kind)
        assertEquals("library://radio/1", station.key)
        assertEquals(radio.currentItem?.mediaItem?.favorite == true, station.favorite)
    }

    @Test fun `Now Playing's menu offers a book or an episode from Audiobookshelf for download`() = listOf(
        "player_queues_get__audiobook",
        "player_queues_get__episode",
    ).forEach { name ->
        val local = queue("2.11", name)
        val item = local.currentItem ?: error("no item")
        val media = item.mediaItem ?: error("no media")
        val mapping = ProviderMapping("li_8xq2", AUDIOBOOKSHELF, "audiobookshelf--Vw3pQe7s")
        val abs = local.copy(currentItem = item.copy(mediaItem = media.copy(providerMappings = listOf(mapping))))
        fun actions(queue: PlayerQueue): List<ItemAction> {
            val target = nowPlaying(queue).moreTarget(yours = true) as ActionTarget.Media
            return mediaActions(target.item, context = target.context).actions
        }
        assertFalse(ItemAction.Download in actions(local))
        assertTrue(ItemAction.Download in actions(abs))
    }

    @Test fun `Now Playing names what an endless mix was made from, and no mix otherwise`() = listOf(
        "2.10",
        "2.11",
    ).forEach { v ->
        val mix = queue(v, "player_queues_get__endless_mix")
        assertEquals("First Light", nowPlaying(mix).mix)
        val skipping = mix.copy(nextItem = mix.currentItem)
        assertEquals("First Light", mapper.nowPlayingNext(skipping, snapshot(skipping), speaker)?.mix)
        assertNull(nowPlaying(queue(v, "player_queues_get__playing")).mix)
        assertNull(nowPlaying(queue(v, "player_queues_get__radio")).mix)
        // A dynamic queue without the mix's source, as an "Infinite Mix" playlist fills one, is no endless mix.
        assertNull(nowPlaying(mix.copy(sources = emptyList())).mix)
        // AirPlay has taken the speaker, while its queue still holds the mix.
        val airplay = Player("player", activeSource = "airplay", currentMedia = PlayerMedia(title = "Elsewhere"))
        assertNull(nowPlaying(mix.copy(active = false), airplay).mix)
    }

    @Test fun `what the DJ says between two songs is told from a song, in Up next and in Now Playing`() {
        val queue = queue("2.11", "player_queues_get__dj_break")
        val item = queue.currentItem ?: error("no item")
        val words = mapper.queueItem(item, item.queueItemId)
        assertTrue(words.track.djBreak)
        assertTrue(words.isCurrent)
        assertEquals("Artist fact + Transition" to "", words.track.title to words.track.artist)
        assertNotNull(words.track.art)
        assertFalse(mapper.queueItem(queue.nextItem ?: error("no next"), item.queueItemId).track.djBreak)

        val playing = nowPlaying(queue)
        assertTrue(playing.djBreak)
        assertEquals("Artist fact + Transition", playing.title)
        assertEquals("ai_radio://sound_effect/djbdee4d328816_005", playing.key)
        assertNull(playing.heart(canWrite = true))
        assertEquals(false, mapper.nowPlayingNext(queue, snapshot(queue), speaker)?.djBreak)
        // A sound effect from another plugin is no DJ break.
        val rain = item.copy(mediaItem = item.mediaItem?.copy(provider = "ambient_sounds"))
        assertFalse(mapper.queueItem(rain, null).track.djBreak)
        assertFalse(nowPlaying(queue.copy(currentItem = rain)).djBreak)
        listOf("2.10", "2.11").forEach { v -> assertFalse(nowPlaying(queue(v, "player_queues_get__playing")).djBreak) }
    }

    @Test fun `shuffle and repeat are for a queue of songs alone`() = listOf("2.10", "2.11").forEach { v ->
        val songs = queue(v, "player_queues_get__playing")
        assertTrue(nowPlaying(songs).canShuffle)
        // A station is one stream, and the server forces shuffle on in a mix.
        assertFalse(nowPlaying(queue(v, "player_queues_get__radio")).canShuffle)
        assertFalse(nowPlaying(queue(v, "player_queues_get__endless_mix")).canShuffle)
        // AirPlay has taken the speaker, so the queue's order is not what plays.
        val airplay = Player("player", activeSource = "airplay", currentMedia = PlayerMedia(title = "Elsewhere"))
        assertFalse(nowPlaying(songs.copy(active = false), airplay).canShuffle)
    }

    @Test fun `2_10 marks what the DJ says the same way`() {
        val item = decodeList("2.10", "player_queues_items__dj_break", QueueItem.serializer()).single()
        val words = mapper.queueItem(item, null)
        assertTrue(words.track.djBreak)
        assertEquals("Artist fact", words.track.title)
    }

    @Test fun `a single names no album, an album does`() {
        assertNull(albumBesides("Lanterns", "Lanterns"))
        assertNull(albumBesides("Lanterns", "lanterns - Single"))
        assertNull(albumBesides("Lanterns", "Lanterns (EP)"))
        assertEquals("Blue Hour", albumBesides("Lanterns", "Blue Hour"))
        assertEquals("Lanterns at Dusk", albumBesides("Lanterns", "Lanterns at Dusk"))
        assertNull(albumBesides("Lanterns", " "))
    }

    @Test fun `a station names the song on air and itself under it`() = listOf("2.10", "2.11").forEach { v ->
        val player = MaJson.decodeFromJsonElement(Player.serializer(), result(v, "players_get__radio"))
        val station = NowPlayingUi(
            title = "Amsel Test Radio",
            artist = "",
            positionAtMs = 0,
            isPlaying = true,
            speaker = SpeakerUi("kitchen", "Kitchen"),
            kind = MediaKind.Radio,
        )
        val media = player.currentMedia ?: PlayerMedia()
        val onAir = station.onAir(player.copy(currentMedia = media.copy(title = "Lanterns", artist = "Marlene Vogt")))
        assertEquals("Lanterns", onAir.title)
        assertEquals("Marlene Vogt · Amsel Test Radio", onAir.artist)
        assertEquals(station, station.onAir(player.copy(currentMedia = media.copy(title = "Amsel Test Radio"))))
    }
}
