package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.MediaType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class SectionSource {
    Pinned,
    RecentlyPlayed,
    Songs,
    Playlists,
    Albums,
    Artists,
    Radio,
    Audiobooks,
    Podcasts,
    Recommendations,
    Search,
}

/** [indexed]: the kind it lists from the library index, shown as loading during the first sync rather than hidden. */
@Serializable
enum class SectionOption(val source: SectionSource, val indexed: MediaType? = null) {
    Pinned(SectionSource.Pinned),

    /** The library's albums until something has been played. */
    Everything(SectionSource.RecentlyPlayed, MediaType.Album),

    /** Recently played on the speaker in use. */
    PlayedHere(SectionSource.RecentlyPlayed, MediaType.Album),

    ContinueListening(SectionSource.RecentlyPlayed),
    RecentSongs(SectionSource.Songs),
    FavoriteSongs(SectionSource.Songs),
    TopSongs(SectionSource.Songs),
    NewSongs(SectionSource.Songs),
    SmartPlaylists(SectionSource.Playlists, MediaType.Playlist),
    YourPlaylists(SectionSource.Playlists, MediaType.Playlist),

    @SerialName("FavouritePlaylists")
    FavoritePlaylists(SectionSource.Playlists, MediaType.Playlist),
    RecentPlaylists(SectionSource.Playlists),
    NewAlbums(SectionSource.Albums, MediaType.Album),
    RecentAlbums(SectionSource.Albums),

    @SerialName("FavouriteAlbums")
    FavoriteAlbums(SectionSource.Albums, MediaType.Album),
    RandomAlbums(SectionSource.Albums, MediaType.Album),
    TopAlbums(SectionSource.Albums),
    TopArtists(SectionSource.Artists),

    @SerialName("FavouriteArtists")
    FavoriteArtists(SectionSource.Artists, MediaType.Artist),
    RecentArtists(SectionSource.Artists),
    AllStations(SectionSource.Radio, MediaType.Radio),

    @SerialName("FavouriteStations")
    FavoriteStations(SectionSource.Radio, MediaType.Radio),
    RecentStations(SectionSource.Radio),
    NewAudiobooks(SectionSource.Audiobooks, MediaType.Audiobook),

    /** The newest episode of every podcast in the library. */
    NewEpisodes(SectionSource.Podcasts),
    YourPodcasts(SectionSource.Podcasts, MediaType.Podcast),

    /** A row a music service offers, such as a Tidal mix: the section's [HomeSection.row]. */
    Recommendations(SectionSource.Recommendations),

    /** A field that opens Search with the keyboard up; it holds no items and is never empty. */
    Search(SectionSource.Search),
}

@Serializable
enum class SectionLayout(val maxItems: Int) {
    Grid(8),
    Small(12),
    Row(12),
    Big(8),

    /** A card for each book or episode, with what is left of it and how far it is. */
    Cards(8),
    List(5),
    ;

    // From four on, a grid shows whole rows (4, 6 or 8), never a lone card; pins all show, as each was chosen.
    fun shown(available: Int, option: SectionOption): Int {
        val fits = minOf(available, maxItems)
        if (this != Grid || option == SectionOption.Pinned || fits < GRID_ROWS_FROM) return fits
        return fits - fits % 2
    }
}

private const val GRID_ROWS_FROM = 4
