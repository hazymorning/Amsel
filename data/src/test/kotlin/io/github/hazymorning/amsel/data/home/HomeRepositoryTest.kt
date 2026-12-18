package io.github.hazymorning.amsel.data.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.hazymorning.amsel.api.MaConnectionException
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.ItemPosition
import io.github.hazymorning.amsel.data.library.ProgressUpdate
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val snapshotFile get() = File(folder.root, "home.json")

    private class FakeLoader(private val speaker: () -> String? = { null }) : SectionLoader {
        val asked = CopyOnWriteArrayList<SectionOption>()
        var failing = emptySet<SectionOption>()
        var round = 0

        var offered = emptyList<RecommendationRow>()

        /** Listed by every option and row, when set. */
        var listed: HomeItem? = null

        override suspend fun load(
            option: SectionOption,
            limit: Int,
            pinned: List<String>,
            previous: SectionItems?,
            rows: List<RecommendationRow>,
        ): SectionItems {
            asked += option
            if (option in failing) throw MaConnectionException("offline")
            listed?.let { item ->
                val items = listOf(item).takeUnless { option == SectionOption.Recommendations }.orEmpty()
                return SectionItems(items, rows = rows.associate { it.key to listOf(item) })
            }
            if (option == SectionOption.Pinned) return SectionItems(pinned.map { HomeItem(it, "album", it) })
            if (option == SectionOption.Recommendations) {
                val mix = { row: RecommendationRow -> HomeItem("tidal://playlist/${row.itemId}", "playlist", row.name) }
                return SectionItems(rows = rows.associate { it.key to listOf(mix(it)) })
            }
            val here = speaker().takeIf { option == SectionOption.PlayedHere }
            return SectionItems(
                listOf(HomeItem("library://album/${option.name}/$round", "album", option.name)),
                speaker = here,
            )
        }

        override suspend fun rows() = offered
    }

    private class Env(
        val repo: HomeRepository,
        val loader: FakeLoader,
        val serverId: MutableStateFlow<String?>,
        val store: DataStore<Preferences>,
    )

    private fun withRepo(
        server: String? = "server-a",
        loader: FakeLoader = FakeLoader(),
        speakers: MutableStateFlow<String?> = MutableStateFlow(null),
        block: suspend (Env) -> Unit,
    ) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) {
                File(folder.root, "home.preferences_pb")
            }
            val ids = MutableStateFlow(server)
            val repo = HomeRepository(loader, HomeLayoutStore(store), snapshotFile, ids, scope, speakers)
            withTimeout(10_000) { block(Env(repo, loader, ids, store)) }
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }

    @Test fun nothingCachedUntilTheFirstRefresh() = withRepo { env ->
        env.repo.load()
        assertNull(env.repo.items.value)
        assertEquals(HomeLayout(), env.repo.layout.value)
    }

    @Test fun continueListeningJoinsAHomeMadeBeforeItOnce() = withRepo { env ->
        env.repo.load()
        env.repo.edit { it.remove("s0").copy(listeningOffered = false) }
        env.repo.offerListening()
        val offered = env.repo.layout.first { it?.listeningOffered == true }!!
        assertEquals(SectionOption.ContinueListening, offered.sections.first().option)
        assertTrue(SectionOption.ContinueListening in env.loader.asked)
        env.repo.edit { it.remove(offered.sections.first().id) }
        val listening = { layout: HomeLayout? ->
            layout!!.sections.any { it.option == SectionOption.ContinueListening }
        }
        env.repo.layout.first { !listening(it) }
        env.repo.offerListening()
        assertFalse(listening(env.repo.layout.value))
    }

    @Test fun playedHereLoadsAgainWhenAnotherSpeakerIsPicked() {
        val inUse = MutableStateFlow<String?>("kitchen")
        withRepo(loader = FakeLoader { inUse.value }, speakers = inUse) { env ->
            env.repo.load()
            env.repo.edit { it.setOption("s2", SectionOption.PlayedHere) }
            assertEquals("kitchen", env.repo.items.value!![SectionOption.PlayedHere]!!.speaker)
            inUse.value = "living-room"
            env.repo.items.first { it?.get(SectionOption.PlayedHere)?.speaker == "living-room" }
        }
    }

    @Test fun refreshLoadsEveryOptionOnHome() = withRepo { env ->
        env.repo.load()
        env.repo.refresh()
        val items = env.repo.items.value!!
        assertEquals(HomeLayout().sections.map { it.option }.toSet(), items.keys)
        assertEquals("NewAlbums", items.getValue(SectionOption.NewAlbums).items.single().name)
    }

    @Test fun aBooksCardShowsItsNewPlaceAtOnceAndKeepsItWhileItPlays() = withRepo { env ->
        env.repo.load()
        env.repo.refresh()
        val card = { env.repo.items.value!!.getValue(SectionOption.ContinueListening).items.single() }
        val uri = card().uri
        env.repo.progress(ProgressUpdate(uri, fullyPlayed = false, positionMs = 120_000))
        assertEquals(120_000L, card().resumeMs)
        // The server saves no place while it plays: a reload brings the older one.
        env.repo.playing(ItemPosition(uri, 180.0))
        env.repo.refresh()
        assertEquals(180_000L, card().resumeMs)
        env.repo.playing(null)
        env.repo.refresh()
        assertNull(card().resumeMs)
    }

    @Test fun aFinishedBookLeavesWhatListsOnlyWhatIsInProgressAndShowsFinishedElsewhere() = withRepo { env ->
        val book = HomeItem("library://audiobook/7", "audiobook", "The Lantern Road", durationSec = 270)
        env.loader.listed = book
        env.repo.load()
        env.repo.edit { it.setRow("s4", IN_PROGRESS).setRow("s3", ADDED) }
        env.repo.refresh()
        val shown = { option: SectionOption -> env.repo.items.value!!.getValue(option) }
        val places = { shown(SectionOption.Recommendations).rows.mapValues { (_, row) -> row.map { it.resumeMs } } }

        env.repo.progress(ProgressUpdate(book.uri, fullyPlayed = false, positionMs = 90_000))
        assertEquals(90_000L, shown(SectionOption.ContinueListening).items.single().resumeMs)
        assertEquals(mapOf(IN_PROGRESS.key to listOf(90_000L), ADDED.key to listOf(90_000L)), places())
        assertEquals(90_000L, shown(SectionOption.Everything).items.single().resumeMs)

        env.repo.progress(ProgressUpdate(book.uri, fullyPlayed = true, positionMs = 0))
        assertTrue(shown(SectionOption.ContinueListening).items.isEmpty())
        val rows = shown(SectionOption.Recommendations).rows
        assertTrue(rows.getValue(IN_PROGRESS.key).isEmpty())
        assertTrue(rows.getValue(ADDED.key).single().fullyPlayed)
        assertTrue(shown(SectionOption.Everything).items.single().fullyPlayed)

        assertTrue(env.repo.listsInProgress(SectionOption.ContinueListening))
        assertTrue(env.repo.listsInProgress(SectionOption.Recommendations, "s4"))
        assertFalse(env.repo.listsInProgress(SectionOption.Recommendations, "s3"))
        assertFalse(env.repo.listsInProgress(SectionOption.Everything))
    }

    @Test fun theNextLaunchPaintsTheSnapshotBeforeAnyRefresh() {
        withRepo { env ->
            env.repo.load()
            env.repo.refresh()
        }
        withRepo { env ->
            env.repo.load()
            assertEquals(HomeLayout().sections.size, env.repo.items.value?.size)
            assertTrue(env.loader.asked.isEmpty())
        }
    }

    @Test fun anotherServersSnapshotIsNotShown() {
        withRepo("server-a") { env ->
            env.repo.load()
            env.repo.refresh()
        }
        withRepo("server-b") { env ->
            env.repo.load()
            assertNull(env.repo.items.value)
        }
    }

    @Test fun loadingDoesNotWaitWhenNoOneIsSignedIn() = withRepo(server = null) { env ->
        env.repo.load()
        assertNull(env.repo.items.value)
    }

    @Test fun aSectionThatFailsKeepsWhatItHad() = withRepo { env ->
        env.repo.load()
        env.repo.refresh()
        val before = env.repo.items.value!!.getValue(SectionOption.Everything)
        env.loader.failing = setOf(SectionOption.Everything)
        env.loader.round = 1
        // The failure is reported once every section has loaded.
        assertThrows(MaConnectionException::class.java) { runBlocking { env.repo.refresh() } }
        assertEquals(before, env.repo.items.value!!.getValue(SectionOption.Everything))
        assertNotEquals(before, env.repo.items.value!!.getValue(SectionOption.NewAlbums))
    }

    @Test fun aFirstLoadThatFailsIsEmptyNotLoadingForEver() = withRepo { env ->
        env.loader.failing = setOf(SectionOption.SmartPlaylists)
        env.repo.load()
        assertThrows(MaConnectionException::class.java) { runBlocking { env.repo.refresh() } }
        assertEquals(SectionItems(), env.repo.items.value!!.getValue(SectionOption.SmartPlaylists))
    }

    @Test fun aRetryAfterAnEditLoadsOnlyWhatFailed() = withRepo { env ->
        env.repo.load()
        env.repo.refresh()
        env.loader.failing = setOf(SectionOption.FavoriteAlbums)
        assertThrows(MaConnectionException::class.java) {
            runBlocking { env.repo.edit { it.setOption("s4", SectionOption.FavoriteAlbums) } }
        }
        env.loader.failing = emptySet()
        env.loader.asked.clear()
        env.repo.reloadFailed()
        assertEquals(listOf(SectionOption.FavoriteAlbums), env.loader.asked.toList())
    }

    @Test fun randomAlbumsChangeOnlyWhenReshuffled() = withRepo { env ->
        env.repo.load()
        env.repo.edit { it.setOption("s4", SectionOption.RandomAlbums) }
        val first = env.repo.items.value!!.getValue(SectionOption.RandomAlbums)
        env.loader.round = 1
        env.repo.refresh()
        assertEquals(first, env.repo.items.value!!.getValue(SectionOption.RandomAlbums))
        env.repo.reshuffle()
        assertNotEquals(first, env.repo.items.value!!.getValue(SectionOption.RandomAlbums))
    }

    @Test fun aPullShufflesRandomAlbumsAnew() = withRepo { env ->
        env.repo.load()
        env.repo.edit { it.setOption("s4", SectionOption.RandomAlbums) }
        val first = env.repo.items.value!!.getValue(SectionOption.RandomAlbums)
        env.loader.round = 1
        env.repo.refresh(reshuffle = true)
        assertNotEquals(first, env.repo.items.value!!.getValue(SectionOption.RandomAlbums))
    }

    @Test fun editsAreStoredAndLoadOnlyWhatIsNew() = withRepo { env ->
        env.repo.load()
        env.repo.refresh()
        env.loader.asked.clear()
        env.repo.edit { it.setLayout("s2", SectionLayout.Big) }
        assertTrue(env.loader.asked.isEmpty())
        env.repo.edit { it.setOption("s3", SectionOption.FavoriteAlbums) }
        assertEquals(listOf(SectionOption.FavoriteAlbums), env.loader.asked)
        val layout = env.repo.layout.first {
            it?.sections?.any { s -> s.option == SectionOption.FavoriteAlbums } == true
        }!!
        assertEquals(SectionLayout.Big, layout.sections.single { it.id == "s2" }.layout)
    }

    @Test fun refreshIndexedLeavesTheServersSectionsAlone() = withRepo { env ->
        env.repo.load()
        env.repo.refreshIndexed()
        assertEquals(
            setOf(
                SectionOption.Everything,
                SectionOption.SmartPlaylists,
                SectionOption.YourPlaylists,
                SectionOption.NewAlbums,
                SectionOption.AllStations,
            ),
            env.loader.asked.toSet(),
        )
    }

    @Test fun anOptionBroughtBackLoadsAfresh() = withRepo { env ->
        env.repo.load()
        env.repo.refresh()
        val option = env.repo.layout.value!!.sections.single { it.id == "s4" }.option
        env.repo.edit { it.setOption("s4", SectionOption.FavoriteAlbums) }
        assertFalse(option in env.repo.items.value!!)
        env.loader.round = 1
        env.repo.edit { it.setOption("s4", option) }
        assertEquals("library://album/${option.name}/1", env.repo.items.value!!.getValue(option).items.single().uri)
    }

    @Test fun pinningShowsThePinInItsSectionAndStoresIt() = withRepo { env ->
        env.repo.load()
        env.repo.edit { it.remove("s1") }
        env.repo.pinToNew("library://album/7", "Mine")
        val made = env.repo.layout.value!!.sections.first()
        assertEquals(SectionOption.Pinned, made.option)
        assertEquals("Mine", made.title)
        assertTrue(env.repo.isPinned("library://album/7"))
        assertEquals(listOf("library://album/7"), env.repo.pinsShown())
        env.repo.pin("library://album/8", made.id)
        assertEquals(listOf("library://album/8", "library://album/7"), env.repo.pinsShown())
        env.repo.unpin("library://album/7")
        assertFalse(env.repo.isPinned("library://album/7"))
        assertEquals(listOf("library://album/8"), env.repo.pinsShown())
        assertEquals(listOf("library://album/8"), HomeLayoutStore(env.store).layout("server-a").sections.first().pins)
    }

    @Test fun seeAllListsTheSectionsOwnPins() = withRepo { env ->
        env.repo.load()
        env.repo.pin("library://album/1", "s1")
        env.repo.pinToNew("library://album/2", "Mine")
        val mine = env.repo.layout.value!!.sections.single { it.title == "Mine" }.id
        assertEquals(listOf("library://album/2"), env.repo.all(SectionOption.Pinned, 500, mine).items.map { it.uri })
        assertEquals(listOf("library://album/1"), env.repo.all(SectionOption.Pinned, 500, "s1").items.map { it.uri })
    }

    @Test fun aSectionOfPinsBroughtBackShowsItsPinsAfterAReload() = withRepo { env ->
        env.repo.load()
        env.repo.pinToNew("library://album/1", "Mine")
        env.repo.pin("library://album/2", "s1")
        val mine = env.repo.layout.value!!.sections.indexOfFirst { it.title == "Mine" }
        val section = env.repo.layout.value!!.sections[mine]
        env.repo.edit { it.remove(section.id) }
        env.repo.refresh()
        assertEquals(listOf("library://album/2"), env.repo.pinsShown())
        env.repo.edit { it.restore(section, mine) }
        assertEquals(setOf("library://album/1", "library://album/2"), env.repo.pinsShown().toSet())
    }

    private fun HomeRepository.pinsShown() = items.value!!.getValue(SectionOption.Pinned).items.map { it.uri }

    @Test fun seeAllAsksForMoreWithoutTouchingTheSnapshot() = withRepo { env ->
        env.repo.load()
        val all = env.repo.all(SectionOption.NewAlbums, limit = 500)
        assertEquals(1, all.items.size)
        assertNull(env.repo.items.value)
    }

    @Test fun signingOutForgetsTheSnapshotButNotTheLayout() = withRepo { env ->
        env.repo.load()
        env.repo.edit { it.remove("s4") }
        env.repo.refresh()
        assertTrue(snapshotFile.exists())
        env.repo.clear()
        assertNull(env.repo.items.value)
        assertFalse(snapshotFile.exists())
        assertEquals(HomeLayout().sections.size - 1, env.repo.layout.value?.sections?.size)
    }

    @Test fun aSnapshotFromBeforeArtistsWoreCoversStillPaints() {
        val artist = """{"uri": "library://artist/3", "kind": "artist", "name": "Aurora Tone"}"""
        snapshotFile.writeText("""{"serverId": "server-a", "sections": {"FavouriteArtists": {"items": [$artist]}}}""")
        withRepo { env ->
            env.repo.load()
            val shown = env.repo.items.value?.get(SectionOption.FavoriteArtists)?.items?.single()
            assertEquals("Aurora Tone", shown?.name)
            assertEquals(emptyList<String>(), shown?.covers)
        }
    }

    @Test fun aRowChosenLoadsAtOnceAndSeeAllListsItsItems() = withRepo { env ->
        env.repo.load()
        env.repo.refresh()
        env.loader.asked.clear()
        env.repo.edit { it.setRow("s4", MIXES) }
        assertEquals(listOf(SectionOption.Recommendations), env.loader.asked.toList())
        env.loader.asked.clear()
        env.repo.edit { it.setRow("s3", RADIO) }
        assertEquals(listOf(SectionOption.Recommendations), env.loader.asked.toList())
        val rows = env.repo.items.value!!.getValue(SectionOption.Recommendations).rows
        assertEquals(setOf(MIXES.key, RADIO.key), rows.keys)
        val seeAll = env.repo.all(SectionOption.Recommendations, 500, "s4")
        assertEquals(listOf("Custom mixes"), seeAll.items.map { it.name })
        assertEquals(listOf("TopArtists"), env.repo.all(SectionOption.TopArtists, 500).items.map { it.name })
    }

    @Test fun theRowsOfferedAreForgottenWithTheirServer() = withRepo { env ->
        env.loader.offered = listOf(MIXES, RADIO)
        env.repo.loadRows()
        assertEquals(listOf(MIXES, RADIO), env.repo.rows.value)
        env.serverId.value = "server-b"
        env.repo.rows.first { it.isEmpty() }
    }

    @Test fun theOldFixedHomeSnapshotIsIgnored() {
        snapshotFile.writeText("""{"jumpBackIn": [], "playlists": [], "recentlyAdded": []}""")
        withRepo { env ->
            env.repo.load()
            assertNull(env.repo.items.value)
        }
    }
}

private val MIXES = RecommendationRow("tidal--Hx7kQ2", "custom_mixes", "Custom mixes")
private val RADIO = RecommendationRow("tidal--Hx7kQ2", "radio_for_you", "Radio stations for you")
private val IN_PROGRESS = RecommendationRow("audiobookshelf--GYw84cJR", "continue-listening", "In progress")
private val ADDED = RecommendationRow("audiobookshelf--GYw84cJR", "recently-added", "Recently added")
