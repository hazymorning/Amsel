package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.api.artistAlbums
import io.github.hazymorning.amsel.api.artistTracks
import io.github.hazymorning.amsel.api.favorites
import io.github.hazymorning.amsel.api.inProgress
import io.github.hazymorning.amsel.api.itemByUri
import io.github.hazymorning.amsel.api.latestEpisodes
import io.github.hazymorning.amsel.api.libraryItems
import io.github.hazymorning.amsel.api.mostPlayed
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.api.recentlyPlayed
import io.github.hazymorning.amsel.api.recommendationItems
import io.github.hazymorning.amsel.api.recommendationRows
import io.github.hazymorning.amsel.data.library.ALBUM_COVERS
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.data.library.LibraryRepository
import io.github.hazymorning.amsel.data.library.fallbackCovers
import io.github.hazymorning.amsel.data.library.playlistCovers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// The library index where it can answer, the server for what changes with every play.
// See docs/API-NOTES.md, "Home sections".
class ServerSectionLoader(
    private val api: MaApi,
    private val library: () -> LibraryRepository,
    // A player id, which is also its queue's id.
    private val speaker: () -> String?,
) : SectionLoader {
    override suspend fun load(
        option: SectionOption,
        limit: Int,
        pinned: List<String>,
        previous: SectionItems?,
        rows: List<RecommendationRow>,
    ): SectionItems {
        val loaded = items(option, limit, pinned, rows, previous)
        val found = covers(loaded.items + loaded.rows.values.flatten(), previous)
        if (found.isEmpty()) return loaded
        fun List<HomeItem>.covered() = map { item -> found[item.uri]?.let { item.copy(covers = it) } ?: item }
        return loaded.copy(items = loaded.items.covered(), rows = loaded.rows.mapValues { it.value.covered() })
    }

    override suspend fun rows(): List<RecommendationRow> = api.recommendationRows()

    private suspend fun items(
        option: SectionOption,
        limit: Int,
        pinned: List<String>,
        rows: List<RecommendationRow>,
        previous: SectionItems?,
    ): SectionItems = when (option) {
        SectionOption.Pinned -> SectionItems(pins(pinned, previous))
        SectionOption.Everything -> recentOrAlbums(limit)
        SectionOption.PlayedHere -> playedHere(limit)
        SectionOption.ContinueListening -> continueListening(limit, previous)
        SectionOption.RecentSongs -> recent(MediaType.Track, limit)
        SectionOption.FavoriteSongs -> server(api.favorites(MediaType.Track, limit))
        SectionOption.TopSongs -> server(api.mostPlayed(MediaType.Track, limit))
        SectionOption.NewSongs -> server(api.libraryItems(MediaType.Track, LibrarySort.RecentlyAdded, limit = limit))
        SectionOption.SmartPlaylists -> index(library().smartPlaylists(limit))
        SectionOption.YourPlaylists -> index(library().ownPlaylists(limit))
        SectionOption.FavoritePlaylists -> favorites(MediaType.Playlist, limit)
        SectionOption.RecentPlaylists -> recent(MediaType.Playlist, limit)
        SectionOption.NewAlbums -> index(library().firstRows(MediaType.Album, LibrarySort.RecentlyAdded, limit))
        SectionOption.RecentAlbums -> recent(MediaType.Album, limit)
        SectionOption.FavoriteAlbums -> favorites(MediaType.Album, limit)
        SectionOption.RandomAlbums -> randomAlbums(limit, previous)
        SectionOption.TopAlbums -> server(api.mostPlayed(MediaType.Album, limit))
        SectionOption.TopArtists -> server(api.mostPlayed(MediaType.Artist, limit))
        SectionOption.FavoriteArtists -> favorites(MediaType.Artist, limit)
        SectionOption.RecentArtists -> recent(MediaType.Artist, limit)
        SectionOption.AllStations -> index(library().firstRows(MediaType.Radio, LibrarySort.AToZ, limit))
        SectionOption.FavoriteStations -> favorites(MediaType.Radio, limit)
        SectionOption.RecentStations -> recent(MediaType.Radio, limit)
        SectionOption.NewAudiobooks -> index(library().firstRows(MediaType.Audiobook, LibrarySort.RecentlyAdded, limit))
        SectionOption.NewEpisodes -> server(api.latestEpisodes().take(limit))
        SectionOption.YourPodcasts -> index(library().firstRows(MediaType.Podcast, LibrarySort.RecentlyPlayed, limit))
        SectionOption.Recommendations -> SectionItems(rows = recommendations(rows, limit, previous))
        SectionOption.Search -> SectionItems()
    }

    private fun index(rows: List<LibraryItemEntity>) = SectionItems(rows.map { it.toHomeItem() })

    // A row the server cannot answer, or answers with `[]` as for a music service that failed or was slow, keeps what
    // it showed; a new one is empty rather than loading for ever. A row of what is in progress is served for an hour
    // and answers `[]` once empty, so it is read as Continue listening (docs/API-NOTES.md, "Music services' rows").
    private suspend fun recommendations(
        rows: List<RecommendationRow>,
        limit: Int,
        previous: SectionItems?,
    ): Map<String, List<HomeItem>> = coroutineScope {
        val before = previous?.rows.orEmpty()
        rows.map { row ->
            async {
                val held = before[row.key].orEmpty()
                val items = orNullOnFailure { api.recommendationItems(row.provider, row.itemId) }?.take(limit)
                row.key to when {
                    items == null -> held
                    row.inProgress -> stillInProgress(items.entries(held).ifEmpty { held })
                    items.isEmpty() -> held
                    else -> server(items).items
                }
            }
        }.awaitAll().toMap()
    }

    // The index covers album artists and library playlists. Another artist or playlist without a picture, such as
    // a guest on someone's song, wears what its page shows, asked once and then kept with the section.
    private suspend fun covers(items: List<HomeItem>, previous: SectionItems?): Map<String, List<String>> {
        val bare = items.filter { it.mediaType in PAGE_COVERED && it.image == null && it.covers.isEmpty() }
        if (bare.isEmpty()) return emptyMap()
        val held = library().rows(bare.map { it.uri }).keys
        val before = (previous?.items.orEmpty() + previous?.rows?.values?.flatten().orEmpty())
            .associateBy({ it.uri }, { it.covers })
        val calls = Semaphore(COVER_CALLS)
        return coroutineScope {
            bare.map { it.uri }.filter { it !in held }.distinct().map { uri ->
                async { uri to before[uri].orEmpty().ifEmpty { calls.withPermit { pageCovers(uri) } } }
            }.awaitAll().toMap().filterValues { it.isNotEmpty() }
        }
    }

    // A library artist's listings are database reads; a music service's would each be a round trip to it. A
    // playlist without a picture is rare enough to be asked for wherever it comes from.
    private suspend fun pageCovers(uri: String): List<String> {
        val item = ItemUri.parse(uri) ?: return emptyList()
        if (item.mediaType == MediaType.Playlist.api) return playlistCovers(api, item)
        val artist = item.takeIf { it.isLibraryItem } ?: return emptyList()
        return orNullOnFailure {
            val albums = api.artistAlbums(artist.itemId, artist.provider)
            fallbackCovers(albums, emptyList()).takeIf { it.size == ALBUM_COVERS }
                ?: fallbackCovers(albums, api.artistTracks(artist.itemId, artist.provider))
        }.orEmpty()
    }

    // Starts with [shown], so See all begins with the albums Home showed.
    private suspend fun randomAlbums(limit: Int, shown: SectionItems?): SectionItems {
        val first = shown?.items.orEmpty()
        val uris = first.mapTo(HashSet()) { it.uri }
        val more = index(library().random(MediaType.Album, limit)).items.filterNot { it.uri in uris }
        return SectionItems((first + more).take(limit))
    }

    private suspend fun favorites(type: MediaType, limit: Int) = index(library().favorites(type, limit))

    private suspend fun recent(type: MediaType, limit: Int) =
        server(api.libraryItems(type, LibrarySort.RecentlyPlayed, limit = limit, playedOnly = true))

    private suspend fun playedHere(limit: Int): SectionItems {
        val here = speaker() ?: return recentOrAlbums(limit)
        val played = server(api.recentlyPlayed(limit, queueId = here))
        return if (played.items.isEmpty()) recentOrAlbums(limit) else played.copy(speaker = here)
    }

    private suspend fun recentOrAlbums(limit: Int): SectionItems {
        val recent = server(api.recentlyPlayed(limit))
        if (recent.items.isNotEmpty()) return recent
        return index(library().firstRows(MediaType.Album, LibrarySort.AToZ, limit)).copy(fallback = true)
    }

    private suspend fun continueListening(limit: Int, previous: SectionItems?) =
        SectionItems(stillInProgress(api.inProgress(limit).entries(previous?.items.orEmpty())))

    // Neither `in_progress_items` nor a row of what is in progress carries the user's own progress, so each item is
    // looked up, and a book's index row takes its progress; one that cannot be looked up keeps its index row, else
    // its entry. See docs/API-NOTES.md, "Audiobooks and podcasts".
    private suspend fun stillInProgress(entries: List<HomeItem>): List<HomeItem> {
        val read = coroutineScope {
            entries.map { async { orNullOnFailure { api.itemByUri(it.uri) } } }.awaitAll()
        }
        val rows = library().rows(entries.zip(read).filter { it.second == null }.map { it.first.uri })
        return entries.zip(read) { entry, fresh ->
            fresh?.let { library().rememberProgress(it) }
            fresh?.toHomeItem() ?: rows[entry.uri]?.toHomeItem() ?: entry
        }.filterNot { it.fullyPlayed }
    }

    // What was shown before stands for a listed item until it is looked up.
    private fun List<MediaItem>.entries(before: List<HomeItem>): List<HomeItem> {
        val shown = before.associateBy { it.uri }
        return map { shown[it.uri] ?: it.toHomeItem() }
    }

    // The index's row where it has one: recently played items carry no artists or owner.
    private suspend fun server(items: List<MediaItem>): SectionItems {
        val rows = library().rows(items.map { it.uri })
        return SectionItems(items.map { rows[it.uri]?.toHomeItem() ?: it.toHomeItem() })
    }

    // A pin neither the index nor the server answers keeps its previous entry, so it never disappears offline.
    private suspend fun pins(uris: List<String>, previous: SectionItems?): List<HomeItem> = coroutineScope {
        val before = previous?.items.orEmpty().associateBy { it.uri }
        val rows = library().rows(uris)
        uris.map { uri ->
            async {
                rows[uri]?.toHomeItem()
                    ?: orNullOnFailure { api.itemByUri(uri) }?.toHomeItem()
                    ?: before[uri]
            }
        }.awaitAll().filterNotNull()
    }
}

/**
 * Options listed from the library index, shown as loading during its first sync rather than hidden. Recently
 * played counts, as its fallback is the index's albums; Pinned does not, as the pins say whether it is empty.
 */
val SectionOption.readsIndex: Boolean
    get() = this != SectionOption.Pinned && this !in FROM_SERVER

val SectionOption.indexKind: MediaType?
    get() = if (!readsIndex) {
        null
    } else {
        when (source) {
            SectionSource.Playlists -> MediaType.Playlist
            SectionSource.Albums, SectionSource.RecentlyPlayed -> MediaType.Album
            SectionSource.Artists -> MediaType.Artist
            SectionSource.Radio -> MediaType.Radio
            SectionSource.Audiobooks -> MediaType.Audiobook
            SectionSource.Podcasts -> MediaType.Podcast
            SectionSource.Pinned, SectionSource.Songs, SectionSource.Recommendations, SectionSource.Search -> null
        }
    }

// See all can list hundreds of artists: their covers are asked a few at a time.
private const val COVER_CALLS = 4

private val PAGE_COVERED = setOf(MediaType.Artist.api, MediaType.Playlist.api)

private val FROM_SERVER = setOf(
    SectionOption.Search,
    SectionOption.Recommendations,
    SectionOption.ContinueListening,
    SectionOption.NewEpisodes,
    SectionOption.RecentSongs,
    SectionOption.FavoriteSongs,
    SectionOption.TopSongs,
    SectionOption.NewSongs,
    SectionOption.RecentPlaylists,
    SectionOption.RecentAlbums,
    SectionOption.TopAlbums,
    SectionOption.TopArtists,
    SectionOption.RecentArtists,
    SectionOption.RecentStations,
)
