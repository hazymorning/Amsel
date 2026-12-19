package io.github.hazymorning.amsel.ui.screens.home

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MaConnectionException
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.home.HomeItem
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.HomeSection
import io.github.hazymorning.amsel.data.home.HomeSource
import io.github.hazymorning.amsel.data.home.SectionItems
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.SpokenWord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val mapper = UiMapper { null }
    private val ready = SessionState.Ready(ServerInfo("s1", "2.10.9", 28), user = null)
    private val offline = SessionState.Offline("Home")

    private fun item(kind: String, n: Int, artist: String? = null) =
        HomeItem("library://$kind/$n", kind, "$kind $n", artistUri = artist)

    private fun items(vararg list: HomeItem, fallback: Boolean = false) = SectionItems(list.toList(), fallback)

    private val snapshot = mapOf(
        SectionOption.Pinned to items(),
        SectionOption.Everything to items(item("album", 1), item("playlist", 2)),
        SectionOption.SmartPlaylists to items(item("playlist", 3)),
        SectionOption.NewAlbums to items(item("album", 4, artist = "library://artist/9")),
    )

    // Shows an edit at once, as HomeRepository does, and stores it when [release] completes. A refresh waits for
    // [refreshed] and then throws [refreshFailure], if any.
    private class FakeHome(
        layout: HomeLayout? = classicLayout(),
        items: Map<SectionOption, SectionItems>? = null,
        val release: CompletableDeferred<Unit>? = null,
        val refreshed: CompletableDeferred<Unit>? = null,
        val refreshFailure: MaException? = null,
    ) : HomeSource {
        override val layout = MutableStateFlow(layout)
        override val items = MutableStateFlow(items)
        override val changes = emptyFlow<SectionOption>()
        override val rows = MutableStateFlow(emptyList<RecommendationRow>())
        var rowsAsked = 0

        override suspend fun loadRows() {
            rowsAsked++
        }

        override suspend fun edit(change: (HomeLayout) -> HomeLayout) {
            layout.value = change(layout.value ?: classicLayout())
            release?.await()
        }

        val refreshes = mutableListOf<Boolean>()

        override suspend fun refresh(reshuffle: Boolean) {
            refreshes += reshuffle
            refreshed?.await()
            refreshFailure?.let { throw it }
        }

        override suspend fun reloadFailed() = Unit
    }

    private fun viewModel(
        home: HomeSource,
        session: StateFlow<SessionState> = MutableStateFlow(ready),
        syncing: Boolean = false,
        uiMapper: UiMapper = mapper,
        libraryEmpty: Flow<Boolean> = MutableStateFlow(false),
        editOnly: Boolean = false,
        messages: MessageController = MessageController(MutableStateFlow(true)),
    ) = HomeViewModel(
        SavedStateHandle(),
        home,
        session,
        MutableStateFlow(syncing),
        MutableStateFlow(emptySet<MediaType>()),
        libraryEmpty,
        uiMapper,
        messages,
        editOnly = editOnly,
    )

    // Collected for the rest of the test, as the screen does: the state is shared only while subscribed.
    private fun TestScope.subscribed(
        home: HomeSource,
        libraryEmpty: Flow<Boolean> = MutableStateFlow(false),
    ): HomeViewModel = viewModel(home, libraryEmpty = libraryEmpty).also { vm ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
    }

    private fun state(
        items: Map<SectionOption, SectionItems>?,
        layout: HomeLayout? = classicLayout(),
        offline: Boolean = false,
        firstSyncs: Set<MediaType> = emptySet(),
        editing: Boolean = false,
    ) = homeState(HomeInputs(layout, items, offline, firstSyncs), editing, mapper::media)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun everySectionPaintsFromItsSnapshotInOrder() {
        val state = state(snapshot)
        assertEquals(classicLayout().sections.map { it.option }, state.sections.map { it.option })
        val recent = state.sections[1]
        assertEquals(listOf("library://album/1", "library://playlist/2"), recent.items.map { it.key })
        assertEquals(SectionLayout.Row, recent.layout)
        assertFalse(recent.loading)
        assertFalse(state.loading)
        assertTrue(state.hasContent)
    }

    @Test fun anEmptySectionIsHiddenOutsideEditMode() {
        val state = state(snapshot)
        assertEquals(listOf("s2", "s3", "s4"), state.visible.map { it.id })
        assertEquals(listOf("s1", "s2", "s3", "s4"), state(snapshot, editing = true).visible.map { it.id })
    }

    @Test fun spokenWordOptionsAreOfferedOnlyWhileTheLibraryHoldsSome() {
        assertFalse(SectionOption.ContinueListening.isOffered(SpokenWord()))
        assertTrue(SectionOption.ContinueListening.isOffered(SpokenWord(podcasts = true)))
        assertTrue(SectionOption.NewAudiobooks.isOffered(SpokenWord(books = true)))
        assertFalse(SectionOption.NewEpisodes.isOffered(SpokenWord(books = true)))
        assertTrue(SectionOption.NewAlbums.isOffered(SpokenWord()))
    }

    @Test fun pinnedWithoutPinsNeverLoads() {
        val pinned = state(null).sections.first()
        assertFalse(pinned.loading)
        assertTrue(pinned.isEmpty)
    }

    @Test fun nothingCachedLoadsWhileConnecting() {
        val state = state(null, offline = isOffline(SessionState.Waiting("Home")))
        assertTrue(state.loading)
        assertEquals(listOf("s2", "s3", "s4"), state.visible.map { it.id })
        assertTrue(state.visible.all { it.loading })
        assertTrue(state(null, offline = isOffline(ready)).loading)
        // Editing keeps every section's options and Add section reachable, loaded or not.
        assertFalse(state.copy(editing = true).loading)
    }

    @Test fun nothingCachedAndOfflineShowsNothingToLoad() {
        val state = state(null, offline = isOffline(offline))
        assertTrue(state.offline)
        assertFalse(state.loading)
        assertTrue(state.visible.isEmpty())
    }

    @Test fun anOptionNewToHomeLoadsWhileTheOthersShow() {
        val layout = classicLayout().setOption("s3", SectionOption.TopArtists)
        val state = state(snapshot, layout)
        assertTrue(state.sections[2].loading)
        assertFalse(state.sections[1].loading)
        assertFalse(state.loading)
    }

    @Test fun indexSectionsLoadWhileTheFirstSyncRuns() {
        val empty = snapshot + (SectionOption.NewAlbums to items())
        assertTrue(state(empty, firstSyncs = setOf(MediaType.Album)).sections[3].loading)
        assertTrue(state(empty).sections[3].isEmpty)
        // Albums synced before: a sync of another kind leaves their empty section empty.
        assertTrue(state(empty, firstSyncs = setOf(MediaType.Playlist)).sections[3].isEmpty)
        val noRecent = snapshot + (SectionOption.RecentAlbums to items())
        val server = classicLayout().setOption("s4", SectionOption.RecentAlbums)
        assertTrue(state(noRecent, server, firstSyncs = setOf(MediaType.Album)).sections[3].isEmpty)
    }

    @Test fun eachLayoutShowsItsShareAndOffersSeeAllBeyondIt() {
        val many = (1..13).map { item("album", it) }
        val all = mapOf(SectionOption.NewAlbums to SectionItems(many))
        fun section(layout: SectionLayout) =
            state(all, classicLayout().setLayout("s4", layout)).sections.single { it.id == "s4" }
        assertEquals(12, section(SectionLayout.Row).items.size)
        assertEquals(12, section(SectionLayout.Small).items.size)
        assertEquals(8, section(SectionLayout.Grid).items.size)
        assertEquals(8, section(SectionLayout.Big).items.size)
        assertEquals(8, section(SectionLayout.Cards).items.size)
        assertEquals(5, section(SectionLayout.List).items.size)
        assertTrue(SectionLayout.entries.all { section(it).more })
        val few = mapOf(SectionOption.NewAlbums to SectionItems(many.take(3)))
        assertFalse(state(few).sections[3].more)
    }

    @Test fun cardsAreOfferedToSectionsOfBooksAndEpisodes() {
        val inProgress = RecommendationRow("audiobookshelf--GYw84cJR", "continue-listening", "In progress")
        val added = RecommendationRow("audiobookshelf--GYw84cJR", "recently-added", "Recently added")
        val layout = classicLayout().setOption("s1", SectionOption.NewEpisodes).setRow("s2", inProgress)
            .setRow("s3", added)
        val spoken = listOf(item("audiobook", 1), item("podcast_episode", 2))
        val rows = { list: List<HomeItem> -> SectionItems(rows = mapOf(added.key to list)) }
        val sections = state(snapshot + (SectionOption.Recommendations to rows(spoken)), layout).sections
        // By the option, by a row of what is in progress before it loads, and by what a row holds.
        assertEquals(listOf(true, true, true, false), sections.map { it.offersCards })
        assertEquals(listOf(false, true, false, false), sections.map { it.inProgress })
        // An album among them leaves cards out; cards once chosen stay offered.
        val mixed = snapshot + (SectionOption.Recommendations to rows(spoken + item("album", 3)))
        assertFalse(state(mixed, layout).sections[2].offersCards)
        assertTrue(state(mixed, layout.setLayout("s3", SectionLayout.Cards)).sections[2].offersCards)
    }

    @Test fun anUnpinnedItemLeavesBeforeTheSectionReloads() {
        val layout = classicLayout().pin("library://album/1", "s1").pin("library://album/2", "s1")
            .unpin("library://album/1")
        val cached = mapOf(SectionOption.Pinned to items(item("album", 2), item("album", 1)))
        assertEquals(listOf("library://album/2"), state(cached, layout).sections.first().items.map { it.key })
    }

    @Test fun movedPinsMoveBeforeTheSectionReloads() {
        val pins = listOf("library://album/1", "library://album/2", "library://album/3")
        val layout = classicLayout().pin(pins[2], "s1").pin(pins[1], "s1").pin(pins[0], "s1")
            .arrangePins("s1", pins.reversed())
        val cached = mapOf(SectionOption.Pinned to items(item("album", 1), item("album", 2), item("album", 3)))
        assertEquals(pins.reversed(), state(cached, layout).sections.first().items.map { it.key })
    }

    @Test fun eachSectionOfPinsShowsItsOwn() {
        val layout = classicLayout().pin("library://album/1", "s1").pinToNew("library://playlist/2", "Mine")
        val cached = mapOf(SectionOption.Pinned to items(item("album", 1), item("playlist", 2)))
        val sections = state(cached, layout).sections
        assertEquals(listOf("library://album/1"), sections[0].items.map { it.key })
        assertEquals("Mine", sections[1].title)
        assertEquals(listOf("library://playlist/2"), sections[1].items.map { it.key })
        // An empty one is not loading: it shows nothing until something is pinned there.
        val empty = state(cached, layout.unpin("library://playlist/2")).sections[1]
        assertTrue(empty.isEmpty)
    }

    @Test fun aSectionRemovedWithItsPinsComesBackOnUndo() {
        val home = FakeHome(classicLayout().pin("library://album/1", "s1").setTitle("s1", "Books"))
        val messages = MessageController(MutableStateFlow(true))
        val vm = viewModel(home, messages = messages)
        vm.remove("s1")
        assertFalse(home.layout.value!!.isPinned("library://album/1"))
        val undo = messages.pending.value.single()
        assertEquals(R.string.home_section_removed, undo.text)
        undo.action!!.run()
        assertEquals(classicLayout().pin("library://album/1", "s1").setTitle("s1", "Books"), home.layout.value)
        // Without pins, nothing is lost and nothing is said.
        vm.remove("s2")
        assertEquals(1, messages.pending.value.size)
    }

    @Test fun editModeShowsEveryPinSoEachCanBeMoved() {
        val pins = (1..10).map { "library://album/$it" }
        val layout = pins.reversed().fold(classicLayout()) { home, pin -> home.pin(pin, "s1") }
        val cached = mapOf(SectionOption.Pinned to SectionItems(pins.map { HomeItem(it, "album", it) }))
        assertEquals(8, state(cached, layout).sections.first().items.size)
        assertEquals(pins, state(cached, layout, editing = true).sections.first().items.map { it.key })
    }

    @Test fun recentlyPlayedFallsBackToYourAlbums() {
        val fallback = snapshot + (SectionOption.Everything to items(item("album", 7), fallback = true))
        val recent = state(fallback).sections[1]
        assertTrue(recent.fallback)
        assertEquals(R.string.home_your_albums, sectionTitle(recent.option, recent.fallback))
        assertEquals(PlaybackR.string.recently_played, sectionTitle(recent.option, fallback = false))
    }

    @Test fun playedHereNamesTheSpeakerItsPlaysAreFrom() {
        val layout = classicLayout().setOption("s2", SectionOption.PlayedHere)
        val kitchen = SpeakerUi("kitchen", "Kitchen")
        val played = mapOf(SectionOption.PlayedHere to SectionItems(listOf(item("album", 7)), speaker = "kitchen"))
        val whole = mapOf(SectionOption.PlayedHere to SectionItems(listOf(item("album", 7))))
        val inputs = { items: Map<SectionOption, SectionItems> ->
            HomeInputs(layout, items, offline = false, firstSyncs = emptySet(), HomeSpeakers(listOf(kitchen)))
        }
        val shown = { items: Map<SectionOption, SectionItems> ->
            homeState(inputs(items), false, mapper::media).sections.single { it.option == SectionOption.PlayedHere }
        }
        assertEquals(kitchen, shown(played).heardOn)
        assertEquals(null, shown(whole).heardOn)
    }

    @Test fun searchIsAFieldThatNeitherLoadsNorEmpties() {
        val layout = classicLayout().setOption("s2", SectionOption.Search)
        val search = homeState(
            HomeInputs(layout, null, false, emptySet()),
            false,
            mapper::media,
        )
            .sections.single { it.option == SectionOption.Search }
        assertFalse(search.loading)
        assertFalse(search.isEmpty)
        assertFalse(search.titled)
    }

    @Test fun theCachedSnapshotPaintsTheFirstFrame() {
        val vm = viewModel(FakeHome(items = snapshot), session = MutableStateFlow(SessionState.Waiting(null)))
        // No subscriber yet: the initial value already has the snapshot, so no skeleton flash.
        assertTrue(vm.state.value.hasContent)
        assertFalse(vm.state.value.loading)
    }

    @Test fun followsTheSnapshotAndTheConnection() = runTest {
        val home = FakeHome()
        val session = MutableStateFlow<SessionState>(SessionState.Waiting("Home"))
        val vm = viewModel(home, session)
        vm.state.test {
            assertTrue(awaitItem().loading)
            session.value = offline
            assertTrue(awaitItem().offline)
            session.value = ready
            assertTrue(awaitItem().loading)
            home.items.value = snapshot
            assertEquals(3, awaitItem().visible.size)
        }
    }

    @Test fun moreOpensTheSheetWithTheAlbumsArtist() {
        val vm = viewModel(FakeHome(items = snapshot))
        val album = vm.state.value.sections[3].items.single()
        assertEquals("library://artist/9", album.artistKey)
    }

    @Test fun editModeStartsAndEnds() = runTest {
        val vm = subscribed(FakeHome(items = snapshot))
        vm.startEditing()
        assertTrue(vm.state.value.editing)
        assertEquals(4, vm.state.value.visible.size)
        vm.doneEditing()
        assertFalse(vm.state.value.editing)
    }

    @Test fun homesEditPageFromSettingsOpensInEditMode() = runTest {
        val vm = viewModel(FakeHome(items = snapshot), editOnly = true)
        assertTrue(vm.state.value.editing)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
        vm.doneEditing()
        assertFalse(vm.state.value.editing)
    }

    @Test fun everyEditShowsBeforeTheStoreHasWrittenIt() = runTest {
        val release = CompletableDeferred<Unit>()
        val home = FakeHome(items = snapshot, release = release)
        val vm = subscribed(home)
        vm.setLayout("s3", SectionLayout.Big)
        vm.moveUp("s3")
        assertEquals(listOf("s1", "s3", "s2", "s4"), vm.state.value.sections.map { it.id })
        assertEquals(SectionLayout.Big, vm.state.value.sections[1].layout)
        release.complete(Unit)
        assertEquals(home.layout.value?.sections?.map { it.id }, vm.state.value.sections.map { it.id })
        assertEquals(SectionLayout.Big, home.layout.value?.sections?.get(1)?.layout)
    }

    @Test fun everyEditOperationReachesTheStore() = runTest {
        val home = FakeHome(items = snapshot)
        val vm = subscribed(home)
        vm.setOption("s4", SectionOption.FavoriteAlbums)
        vm.setLayout("s4", SectionLayout.List)
        vm.moveDown("s2")
        vm.move("s4", 0)
        vm.remove("s1")
        vm.add(SectionOption.FavoriteSongs)
        val expected = classicLayout()
            .setOption("s4", SectionOption.FavoriteAlbums)
            .setLayout("s4", SectionLayout.List)
            .moveDown("s2")
            .move("s4", 0)
            .remove("s1")
            .add(SectionOption.FavoriteSongs)
        assertEquals(expected, home.layout.value)
        assertEquals(expected.sections.map { it.id }, vm.state.value.sections.map { it.id })
    }

    @Test fun homeGoesOnTakingSectionsPastSix() = runTest {
        val vm = subscribed(FakeHome(items = snapshot))
        repeat(4) { vm.add(SectionOption.Everything) }
        assertEquals(8, vm.state.value.sections.size)
    }

    @Test fun aHomeWithNothingToShowAsksWhetherTheLibraryIsEmpty() = runTest {
        val nothing = snapshot.mapValues { items() }
        assertEquals(true, subscribed(FakeHome(items = nothing), MutableStateFlow(true)).state.value.libraryEmpty)
        val vm = subscribed(FakeHome(items = nothing), MutableStateFlow(false))
        assertTrue(vm.state.value.showsNothing)
        assertEquals(false, vm.state.value.libraryEmpty)
        vm.startEditing()
        assertFalse(vm.state.value.showsNothing)
    }

    @Test fun aRowsSectionLoadsUntilItsRowCameThenShowsIt() {
        val layout = classicLayout().setRow("s3", MIXES)
        val waiting = state(snapshot + (SectionOption.Recommendations to items()), layout)
        assertTrue(waiting.sections.single { it.id == "s3" }.loading)
        val rows = SectionItems(rows = mapOf(MIXES.key to listOf(item("playlist", 7))))
        val shown = state(snapshot + (SectionOption.Recommendations to rows), layout).sections.single { it.id == "s3" }
        assertFalse(shown.loading)
        assertEquals(MIXES, shown.row)
        assertEquals(listOf("library://playlist/7"), shown.items.map { it.key })
    }

    @Test fun editingAsksWhichRowsTheMusicServicesOffer() = runTest {
        val home = FakeHome(items = snapshot)
        val vm = subscribed(home)
        assertEquals(0, home.rowsAsked)
        vm.startEditing()
        assertEquals(1, home.rowsAsked)
        home.rows.value = listOf(MIXES)
        assertEquals(listOf(MIXES), vm.state.value.rows)
        vm.setRow("s3", MIXES)
        assertEquals(MIXES, home.layout.value?.sections?.single { it.id == "s3" }?.row)
    }

    @Test fun aHomeWithSomethingToShowNeverAsksTheIndex() = runTest {
        val index = MutableStateFlow(false)
        val vm = subscribed(FakeHome(items = snapshot), index)
        assertFalse(vm.state.value.showsNothing)
        assertEquals(0, index.subscriptionCount.value)
    }

    @Test fun aPullLoadsEverySectionAnewRandomAlbumsToo() = runTest {
        val refreshed = CompletableDeferred<Unit>()
        val home = FakeHome(items = snapshot, refreshed = refreshed)
        val vm = subscribed(home)
        vm.refresh()
        assertTrue(vm.state.value.refreshing)
        vm.refresh()
        refreshed.complete(Unit)
        assertFalse(vm.state.value.refreshing)
        assertEquals("a second pull while one runs loads nothing more", listOf(true), home.refreshes)
    }

    @Test fun aPullThatFailsSaysSoAndOffersRetry() = runTest {
        val home = FakeHome(items = snapshot, refreshFailure = MaConnectionException("Not connected"))
        val messages = MessageController(MutableStateFlow(true))
        val vm = viewModel(home, messages = messages)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
        vm.refresh()
        assertFalse(vm.state.value.refreshing)
        val failed = messages.pending.value.single()
        assertEquals(R.string.home_refresh_failed, failed.text)
        checkNotNull(failed.retry).invoke()
        assertEquals(listOf(true, true), home.refreshes)
    }
}

private val MIXES = RecommendationRow("tidal--Hx7kQ2", "custom_mixes", "Custom mixes")

// An earlier default layout, without Continue listening.
private fun classicLayout() = HomeLayout(
    listOf(
        HomeSection("s1", SectionOption.Pinned, SectionLayout.Grid),
        HomeSection("s2", SectionOption.Everything, SectionLayout.Row),
        HomeSection("s3", SectionOption.SmartPlaylists, SectionLayout.Row),
        HomeSection("s4", SectionOption.NewAlbums, SectionLayout.Row),
    ),
)
