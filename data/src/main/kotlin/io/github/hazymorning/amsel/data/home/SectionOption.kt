package io.github.hazymorning.amsel.data.home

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

@Serializable
enum class SectionOption(val source: SectionSource) {
    Pinned(SectionSource.Pinned),
    Everything(SectionSource.RecentlyPlayed),

    /** Recently played on the speaker in use. */
    PlayedHere(SectionSource.RecentlyPlayed),

    ContinueListening(SectionSource.RecentlyPlayed),
    RecentSongs(SectionSource.Songs),
    FavoriteSongs(SectionSource.Songs),
    TopSongs(SectionSource.Songs),
    NewSongs(SectionSource.Songs),
    SmartPlaylists(SectionSource.Playlists),
    YourPlaylists(SectionSource.Playlists),

    @SerialName("FavouritePlaylists")
    FavoritePlaylists(SectionSource.Playlists),
    RecentPlaylists(SectionSource.Playlists),
    NewAlbums(SectionSource.Albums),
    RecentAlbums(SectionSource.Albums),

    @SerialName("FavouriteAlbums")
    FavoriteAlbums(SectionSource.Albums),
    RandomAlbums(SectionSource.Albums),
    TopAlbums(SectionSource.Albums),
    TopArtists(SectionSource.Artists),

    @SerialName("FavouriteArtists")
    FavoriteArtists(SectionSource.Artists),
    RecentArtists(SectionSource.Artists),
    AllStations(SectionSource.Radio),

    @SerialName("FavouriteStations")
    FavoriteStations(SectionSource.Radio),
    RecentStations(SectionSource.Radio),
    NewAudiobooks(SectionSource.Audiobooks),

    /** The newest episode of every podcast in the library. */
    NewEpisodes(SectionSource.Podcasts),
    YourPodcasts(SectionSource.Podcasts),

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
