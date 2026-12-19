package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.home.SectionLayout.Big
import io.github.hazymorning.amsel.data.home.SectionLayout.Cards
import io.github.hazymorning.amsel.data.home.SectionLayout.Grid
import io.github.hazymorning.amsel.data.home.SectionLayout.List
import io.github.hazymorning.amsel.data.home.SectionLayout.Row
import io.github.hazymorning.amsel.data.home.SectionLayout.Small
import io.github.hazymorning.amsel.data.home.SectionOption.AllStations
import io.github.hazymorning.amsel.data.home.SectionOption.ContinueListening
import io.github.hazymorning.amsel.data.home.SectionOption.Everything
import io.github.hazymorning.amsel.data.home.SectionOption.FavoriteStations
import io.github.hazymorning.amsel.data.home.SectionOption.NewAlbums
import io.github.hazymorning.amsel.data.home.SectionOption.Pinned
import io.github.hazymorning.amsel.data.home.SectionOption.Search
import io.github.hazymorning.amsel.data.home.SectionOption.SmartPlaylists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    // An earlier default, without Continue listening.
    private val home = HomeLayout(
        listOf(
            HomeSection("s1", Pinned, Grid),
            HomeSection("s2", Everything, Row),
            HomeSection("s3", SmartPlaylists, Row),
            HomeSection("s4", NewAlbums, Row),
        ),
    )

    private fun HomeLayout.options() = sections.map { it.option }

    private fun HomeLayout.ids() = sections.map { it.id }

    @Test fun aNewPersonGetsSearchThenContinueListeningPinnedAndRows() {
        val fresh = HomeLayout()
        assertEquals(
            listOf(
                Search,
                ContinueListening,
                Pinned,
                Everything,
                SectionOption.YourPlaylists,
                NewAlbums,
                SectionOption.TopArtists,
                SmartPlaylists,
                AllStations,
            ),
            fresh.options(),
        )
        assertEquals(listOf(Row, Cards, Grid, Row, List, Row, Small, Row, Small), fresh.sections.map { it.layout })
        // Search and Continue listening have no heading; the rest have theirs.
        assertEquals(
            listOf(false, false, true, true, true, true, true, true, true),
            fresh.sections.map {
                it.showsTitle
            },
        )
        // Sections from an earlier default keep their ids, so their snapshots still show.
        assertEquals(listOf("s5", "s0", "s1", "s2", "s8", "s4", "s6", "s3", "s7"), fresh.ids())
        assertTrue(fresh.sections.all { it.pins.isEmpty() })
        assertSame(fresh, fresh.offerListening())
    }

    @Test fun theEarlierDefaultsFavouriteStationsReadAsEveryStation() {
        val earlier = HomeLayout(
            HomeLayout.DEFAULT_SECTIONS.map { if (it.id == "s7") it.copy(option = FavoriteStations) else it },
            stationsWidened = false,
        )
        val widened = HomeLayout.decode(earlier.encode())
        assertEquals(AllStations, widened.sections.last().option)
        // Resized or renamed by the user, favourite stations stay favourite stations.
        val resized = earlier.setLayout("s7", Row)
        assertEquals(FavoriteStations, HomeLayout.decode(resized.encode()).sections.last().option)
        val named = earlier.setTitle("s7", "Sender")
        assertEquals(FavoriteStations, HomeLayout.decode(named.encode()).sections.last().option)
        // Chosen after the widening, they stay as chosen.
        val chosen = widened.setOption("s7", FavoriteStations)
        assertEquals(FavoriteStations, HomeLayout.decode(chosen.encode()).sections.last().option)
    }

    @Test fun aResetBringsBackANewPersonsSectionsAndKeepsThoseWithPins() {
        assertEquals(HomeLayout().sections, home.remove("s2").reset().sections)
        // The new section takes s2, which a default also has; an empty section of pins goes.
        val mine = home.pin("library://album/9", "s1").remove("s2").pinToNew("library://album/8", "Books")
            .setOption("s4", Pinned)
        val reset = mine.reset()
        assertEquals(listOf("s5", "s0", "s1", "s2", "s9", "s8", "s4", "s6", "s3", "s7"), reset.ids())
        assertEquals(
            listOf(Search, ContinueListening, Pinned, Pinned, Everything, SectionOption.YourPlaylists, NewAlbums),
            reset.options().take(7),
        )
        assertEquals(listOf("library://album/9"), reset.sections[2].pins)
        assertEquals("Books", reset.sections[3].title)
        assertEquals(listOf("library://album/8"), reset.sections[3].pins)
    }

    @Test fun aHomeMadeBeforeContinueListeningGetsItOnceAtTheTop() {
        val stored = HomeLayout.decode(home.encode().replace("\"listeningOffered\":true", "\"listeningOffered\":false"))
        assertFalse(stored.listeningOffered)
        val offered = stored.offerListening()
        assertEquals(listOf(ContinueListening, Pinned, Everything, SmartPlaylists, NewAlbums), offered.options())
        assertEquals(Cards, offered.sections.first().layout)
        assertTrue(offered.listeningOffered)
        // Once removed, it is not offered again.
        val removed = offered.remove(offered.sections.first().id)
        assertSame(removed, removed.offerListening())
        // An old stored layout never had the flag: it reads as not offered yet.
        assertFalse(HomeLayout.decode("""{"sections": [], "pinned": []}""").listeningOffered)
    }

    @Test fun continueListeningsCardsStayCardsNowThatBigCoversAreCovers() {
        val stored = """{"sections": [
            {"id": "s0", "option": "ContinueListening", "layout": "Big"},
            {"id": "s4", "option": "NewAlbums", "layout": "Big"}
        ], "listeningOffered": true, "stationsWidened": true}"""
        val read = HomeLayout.decode(stored)
        assertEquals(listOf(Cards, Big), read.sections.map { it.layout })
        assertTrue(read.cardsSplit)
        // Big covers chosen since then stay big covers.
        val chosen = read.setLayout("s0", Big)
        assertEquals(Big, HomeLayout.decode(chosen.encode()).sections.first().layout)
    }

    @Test fun continueListeningIsOfferedToAHomeOfAnyLength() {
        val long = generateSequence(home) { it.add(Everything) }.elementAt(8).copy(listeningOffered = false)
        val offered = long.offerListening()
        assertEquals(ContinueListening, offered.sections.first().option)
        assertEquals(long.sections, offered.sections.drop(1))
        assertTrue(offered.listeningOffered)
    }

    @Test fun everyOptionHasItsSource() {
        assertEquals(SectionSource.RecentlyPlayed, ContinueListening.source)
        assertEquals(SectionSource.Playlists, SmartPlaylists.source)
        assertEquals(SectionSource.RecentlyPlayed, Everything.source)
    }

    @Test fun addingPutsTheChosenOptionAfterTheLastSectionAsARow() {
        val added = home.add(SectionOption.RecentSongs)
        assertEquals(HomeSection("s5", SectionOption.RecentSongs, Row), added.sections.last())
        assertEquals(home.sections, added.sections.dropLast(1))
        val mixes = RecommendationRow("tidal--1", "mixes", "Your mixes")
        val row = added.add(SectionOption.Recommendations, mixes).sections.last()
        assertEquals(HomeSection("s6", SectionOption.Recommendations, Row, row = mixes), row)
    }

    @Test fun anAddedSectionIsLaidOutAsANewHomeHasIt() {
        val options = listOf(ContinueListening, Pinned, SectionOption.YourPlaylists, AllStations)
        val added = options.fold(HomeLayout(emptyList())) { layout, option -> layout.add(option) }
        assertEquals(listOf(Cards, Grid, List, Small), added.sections.map { it.layout })
    }

    @Test fun homeTakesAsManySectionsAsThePersonAdds() {
        val long = generateSequence(home) { it.add(Everything) }.elementAt(12)
        assertEquals(home.sections.size + 12, long.sections.size)
        assertEquals(long.ids().distinct(), long.ids())
    }

    @Test fun newIdsNeverRepeatOneInUse() {
        val gap = home.remove("s2").add(Everything)
        assertEquals(listOf("s1", "s3", "s4", "s2"), gap.ids())
    }

    @Test fun removeTakesOnlyThatSection() {
        assertEquals(listOf("s1", "s3", "s4"), home.remove("s2").ids())
        assertFalse(home.pin("library://album/1", "s1").remove("s1").isPinned("library://album/1"))
        assertEquals(home, home.remove("nope"))
    }

    @Test fun moveReordersAndClampsToTheEnds() {
        assertEquals(listOf("s1", "s3", "s4", "s2"), home.move("s2", 3).ids())
        assertEquals(listOf("s4", "s1", "s2", "s3"), home.move("s4", -5).ids())
        assertEquals(listOf("s1", "s3", "s4", "s2"), home.move("s2", 99).ids())
        assertEquals(home, home.move("nope", 0))
    }

    @Test fun moveUpAndDownStepOnePlaceAndStopAtTheEnds() {
        assertEquals(listOf("s1", "s3", "s2", "s4"), home.moveDown("s2").ids())
        assertEquals(listOf("s2", "s1", "s3", "s4"), home.moveUp("s2").ids())
        assertEquals(home, home.moveUp("s1"))
        assertEquals(home, home.moveDown("s4"))
    }

    @Test fun anotherOptionLetsGoOfThePinsAndTheSameKeepsThemAndTheName() {
        val mine = home.pin("library://album/1", "s1").setTitle("s1", "Books")
        assertEquals(mine, mine.setOption("s1", Pinned))
        val changed = mine.setOption("s1", NewAlbums)
        assertFalse(changed.isPinned("library://album/1"))
        assertEquals(null, changed.sections.first().title)
        assertTrue(changed.setOption("s1", Pinned).sections.first().pins.isEmpty())
    }

    @Test fun aSectionPutBackTakesItsPlaceAndThePinsNotPutElsewhereSince() {
        val mine = home.pin("a", "s1").pin("b", "s1").setOption("s3", Pinned)
        val section = mine.sections.first()
        val back = mine.remove("s1").pin("b", "s3").restore(section, 0)
        assertEquals(listOf("s1", "s2", "s3", "s4"), back.ids())
        assertEquals(listOf("a"), back.sections.first().pins)
        assertEquals(listOf("b"), back.sections[2].pins)
        // In place of the section it became.
        assertEquals(mine, mine.setOption("s1", NewAlbums).restore(section, 0))
    }

    @Test fun choosingAnOptionKeepsTheLayout() {
        val changed = home.setOption("s3", SectionOption.TopArtists).sections[2]
        assertEquals(SectionOption.TopArtists, changed.option)
        assertEquals(Row, changed.layout)
    }

    @Test fun cardsStayForBooksAndEpisodesAndBecomeBigCoversForAnythingElse() {
        val cards = HomeLayout(listOf(HomeSection("s1", ContinueListening, Cards)))
        fun HomeLayout.layout() = sections.single().layout
        assertEquals(Cards, cards.setOption("s1", SectionOption.NewEpisodes).layout())
        assertEquals(Big, cards.setOption("s1", NewAlbums).layout())
        val inProgress = RecommendationRow("audiobookshelf--GYw84cJR", "continue-listening", "In progress")
        assertEquals(Cards, cards.setRow("s1", inProgress).layout())
        val added = RecommendationRow("audiobookshelf--GYw84cJR", "recently-added", "Recently added")
        assertEquals(Big, cards.setRow("s1", added).layout())
        assertEquals(Row, cards.setLayout("s1", Row).setOption("s1", NewAlbums).layout())
    }

    @Test fun choosingALayoutKeepsTheOption() {
        val changed = home.setLayout("s2", Big).sections[1]
        assertEquals(Big, changed.layout)
        assertEquals(Everything, changed.option)
    }

    @Test fun everySectionButSearchShowsItsTitleUntilThePersonSaysOtherwise() {
        assertTrue(home.sections.all { it.showsTitle })
        val search = home.setOption("s3", Search)
        assertFalse(search.sections[2].showsTitle)
        assertTrue(search.setTitled("s3", true).sections[2].showsTitle)
        assertFalse(home.setTitled("s2", false).sections[1].showsTitle)
        // A new option resets the heading to its default: hidden for Search, shown for the rest.
        assertTrue(home.setTitled("s2", false).setOption("s2", SectionOption.TopArtists).sections[1].showsTitle)
    }

    @Test fun aHiddenTitleIsKeptAndAHomeStoredBeforeItStillReads() {
        val hidden = home.setTitled("s2", false).setOption("s3", Search).setTitled("s3", true)
        assertEquals(hidden, HomeLayout.decode(hidden.encode()))
        val older = """{"sections": [{"id": "s1", "option": "Search", "layout": "Row"},
            {"id": "s2", "option": "NewAlbums", "layout": "Row"}]}"""
        assertEquals(listOf(false, true), HomeLayout.decode(older).sections.map { it.showsTitle })
    }

    @Test fun aHomeStoredWithTheSpeakersRowReadsWithoutIt() {
        val older = """{"sections": [{"id": "s5", "option": "Search", "layout": "Row"},
            {"id": "s6", "option": "Speakers", "layout": "Row"},
            {"id": "s2", "option": "Everything", "layout": "Row"}]}"""
        assertEquals(listOf("s5", "s2"), HomeLayout.decode(older).ids())
    }

    @Test fun pinsStoredBeforeSectionsHeldTheirOwnGoToTheFirstSectionOfPins() {
        val older = """{"sections": [{"id": "s2", "option": "Everything", "layout": "Row"},
            {"id": "s1", "option": "Pinned", "layout": "Grid"}, {"id": "s3", "option": "Pinned", "layout": "List"}],
            "pinned": ["library://album/1", "library://album/2", "library://album/1"]}"""
        val read = HomeLayout.decode(older)
        assertEquals(listOf("library://album/1", "library://album/2"), read.sections[1].pins)
        assertTrue(read.sections[2].pins.isEmpty())
        assertEquals(read, HomeLayout.decode(read.encode()))
        // Without a section of pins, they had nowhere to show.
        val nowhere = """{"sections": [{"id": "s2", "option": "Everything", "layout": "Row"}], "pinned": ["a"]}"""
        assertFalse(HomeLayout.decode(nowhere).isPinned("a"))
    }

    @Test fun pinsGoFirstAndOnlyOnce() {
        val pinned = home.pin("library://album/1", "s1").pin("library://playlist/2", "s1")
            .pin("library://album/1", "s1")
        assertEquals(listOf("library://album/1", "library://playlist/2"), pinned.sections.first().pins)
        assertTrue(pinned.isPinned("library://playlist/2"))
        assertEquals(home.ids(), pinned.ids())
    }

    @Test fun aPinIsInOneSectionOnlyAndOnlyASectionOfPinsTakesOne() {
        val two = home.setOption("s4", Pinned).pin("a", "s1").pin("b", "s1")
        val moved = two.pin("a", "s4")
        assertEquals(listOf("b"), moved.sections.first().pins)
        assertEquals(listOf("a"), moved.sections.last().pins)
        assertEquals(two, two.pin("c", "s2"))
        assertEquals(two, two.pin("c", "gone"))
        // A pin read in two sections stays in the first.
        val doubled = HomeLayout(listOf("s1", "s4").map { HomeSection(it, Pinned, Grid, pins = listOf("a")) })
        assertEquals(listOf(listOf("a"), emptyList()), HomeLayout.decode(doubled.encode()).sections.map { it.pins })
    }

    @Test fun arrangingPinsKeepsThoseHomeCouldNotShowInPlace() {
        val pins = home.pin("d", "s1").pin("c", "s1").pin("b", "s1").pin("a", "s1")
        // "b" did not load, so Home showed a, c, d; the user moved d to the top.
        val arranged = pins.arrangePins("s1", listOf("d", "a", "c", "gone"))
        assertEquals(listOf("d", "b", "a", "c"), arranged.sections.first().pins)
        assertEquals(pins.ids(), arranged.ids())
    }

    @Test fun unpinForgetsThePinButKeepsTheSection() {
        val unpinned = home.pin("library://album/1", "s1").unpin("library://album/1")
        assertTrue(unpinned.sections.first().pins.isEmpty())
        assertEquals(Pinned, unpinned.sections.first().option)
    }

    @Test fun aNewSectionOfPinsFollowsTheLastOneOrOpensHome() {
        val first = home.remove("s1").pinToNew("library://album/1", "  Books  ")
        assertEquals(listOf(Pinned, Everything, SmartPlaylists, NewAlbums), first.options())
        val made = first.sections.first()
        assertEquals(HomeSection("s1", Pinned, Grid, "Books", pins = listOf("library://album/1")), made)
        // Out of its section, into the new one after it.
        val second = home.pin("a", "s1").pinToNew("a", "Kids")
        assertEquals(listOf("s1", "s5", "s2", "s3", "s4"), second.ids())
        assertEquals(listOf(emptyList(), listOf("a")), second.sections.take(2).map { it.pins })
    }

    @Test fun aNewSectionOfPinsTakesNoSectionAway() {
        val long = home.remove("s1").add(Everything).add(NewAlbums).add(AllStations)
        val pinned = long.pinToNew("library://album/1", "Mine")
        assertEquals(Pinned, pinned.sections.first().option)
        assertEquals(long.sections, pinned.sections.drop(1))
    }

    @Test fun eachSectionLoadsItsFirstPins() {
        val two = home.setOption("s4", Pinned).pin("c", "s4").pin("b", "s1").pin("a", "s1")
        assertEquals(listOf("a", "c"), two.pins(1))
        assertEquals(listOf("c"), two.pins(13, "s4"))
        assertEquals(emptyList<String>(), two.pins(13, "s2"))
    }

    @Test fun aGridShowsWholeRowsButEveryPin() {
        assertEquals(listOf(1, 2, 3, 4, 4, 6, 6, 8, 8), (1..9).map { Grid.shown(it, Everything) })
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 8), (1..9).map { Grid.shown(it, Pinned) })
        assertEquals(12, Row.shown(13, Everything))
        assertEquals(8, Big.shown(13, Everything))
        assertEquals(5, List.shown(13, Pinned))
        assertEquals(3, List.shown(3, Everything))
        assertEquals(0, Row.shown(0, Everything))
    }

    @Test fun storedLayoutsReadBackTheSame() {
        val edited = home.add(SectionOption.TopSongs).setLayout("s3", List).move("s4", 0).pin("library://radio/1", "s1")
        assertEquals(edited, HomeLayout.decode(edited.encode()))
    }

    @Test fun nothingStoredMeansTheDefaults() {
        assertEquals(HomeLayout(), HomeLayout.decode(null))
        assertEquals(HomeLayout(), HomeLayout.decode(""))
        assertEquals(HomeLayout(), HomeLayout.decode("not json"))
        assertEquals(HomeLayout(), HomeLayout.decode("[1, 2]"))
        assertEquals(HomeLayout(), HomeLayout.decode("""{"pinned": []}"""))
    }

    @Test fun anEmptiedHomeStaysEmpty() {
        val empty = HomeLayout.decode("""{"sections": [], "pinned": []}""")
        assertTrue(empty.sections.isEmpty())
    }

    @Test fun anUnknownSectionIsDroppedNotTheWholeHome() {
        val json = """
            {"sections": [
                {"id": "s1", "source": "Albums", "option": "NewAlbums", "layout": "Grid"},
                {"id": "s2", "source": "Genres", "option": "NewGenres", "layout": "Row"},
                {"id": "s3", "source": "Radio", "option": "AllStations", "layout": "Carousel"}
            ], "pinned": ["library://album/1", "library://album/1"]}
        """.trimIndent()
        assertEquals(listOf("s1"), HomeLayout.decode(json).ids())
    }

    @Test fun aLayoutStoredWithItsSourcesStillReads() {
        val json = """{"sections": [{"id": "s1", "source": "Radio", "option": "TopArtists", "layout": "List"}]}"""
        assertEquals(SectionOption.TopArtists, HomeLayout.decode(json).sections.single().option)
    }

    @Test fun aFavoriteSectionStoredUnderItsFirstNameStillReads() {
        val json = """{"sections": [{"id": "s1", "option": "FavouriteAlbums", "layout": "Row"}]}"""
        assertEquals(SectionOption.FavoriteAlbums, HomeLayout.decode(json).sections.single().option)
    }

    @Test fun aRowIsChosenAsAnOptionIs() {
        val mixes = RecommendationRow("tidal--Hx7kQ2", "custom_mixes", "Custom mixes")
        val named = home.pin("library://album/1", "s1").setTitle("s1", "Mine").setRow("s1", mixes)
        val section = named.sections.first()
        assertEquals(SectionOption.Recommendations, section.option)
        assertEquals(mixes, section.row)
        assertEquals(null, section.title)
        assertEquals(emptyList<String>(), section.pins)
        assertEquals(named, named.setRow("s1", mixes))
        assertEquals(listOf(mixes), named.setRow("s2", mixes).rows())
        assertEquals(listOf(mixes), named.rows("s1"))
        assertEquals(emptyList<RecommendationRow>(), named.rows("s2"))
        assertEquals(null, named.setOption("s1", Pinned).sections.first().row)
    }

    @Test fun aRowStoredStaysAndASectionOfRowsWithoutOneIsDropped() {
        val mixes = RecommendationRow("tidal--Hx7kQ2", "custom_mixes", "Custom mixes")
        val stored = HomeLayout.decode(home.setRow("s2", mixes).encode())
        assertEquals(mixes, stored.sections.single { it.id == "s2" }.row)
        val json = """{"sections": [{"id": "s1", "option": "Recommendations", "layout": "Row"}]}"""
        assertEquals(emptyList<HomeSection>(), HomeLayout.decode(json).sections)
    }

    @Test fun aLongStoredHomeReadsWholeWithEachIdOnce() {
        val many = (1..10).joinToString(",") {
            """{"id": "s${minOf(it, 9)}", "option": "NewAlbums", "source": "Albums", "layout": "Row"}"""
        }
        val layout = HomeLayout.decode("""{"sections": [$many]}""")
        assertEquals((1..9).map { "s$it" }, layout.ids())
    }
}
