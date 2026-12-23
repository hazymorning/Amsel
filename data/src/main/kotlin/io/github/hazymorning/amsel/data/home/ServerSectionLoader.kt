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
import io.github.hazymorning.amsel.data.library.mapAFewAtATime
import io.github.hazymorning.amsel.data.library.playlistCovers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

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

    // A row the server cannot answer, or answers with `[]` as for a service that failed or was slow, keeps what it
    // showed. A row of what is in progress is cached for an hour, so it is read as Continue listening.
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

    // The index covers album artists and library playlists. Another one without a picture wears what its page shows,
    // asked once and kept with the section.
    private suspend fun covers(items: List<HomeItem>, previous: SectionItems?): Map<String, List<String>> {
        val bare = items.filter { it.mediaType in PAGE_COVERED && it.image == null && it.covers.isEmpty() }
        if (bare.isEmpty()) return emptyMap()
        val held = library().rows(bare.map { it.uri }).keys
        val before = (previous?.items.orEmpty() + previous?.rows?.values?.flatten().orEmpty())
            .associateBy({ it.uri }, { it.covers })
        val unheld = bare.map { it.uri }.filter { it !in held }.distinct()
        return mapAFewAtATime(unheld) { uri -> uri to before[uri].orEmpty().ifEmpty { pageCovers(uri) } }
            .toMap().filterValues { it.isNotEmpty() }
    }

    // A library artist's listings are database reads; a music service's would each be a round trip to it.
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

    // The listing carries no progress, so each item is looked up; one that cannot be keeps its index row, else its
    // entry.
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

private val PAGE_COVERED = setOf(MediaType.Artist.api, MediaType.Playlist.api)
