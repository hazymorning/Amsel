package io.github.hazymorning.amsel.ui.screens.home

import androidx.annotation.StringRes
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.data.home.SectionSource
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.model.SpokenWord

/** The layout never appears in a section's title. */
@get:StringRes
internal val SectionOption.title: Int
    get() = when (this) {
        SectionOption.Pinned -> R.string.home_option_pinned
        SectionOption.Everything, SectionOption.PlayedHere -> PlaybackR.string.recently_played
        SectionOption.ContinueListening -> PlaybackR.string.continue_listening
        SectionOption.RecentSongs -> R.string.home_option_recent_songs
        SectionOption.FavoriteSongs -> R.string.home_option_favorite_songs
        SectionOption.TopSongs -> R.string.home_option_top_songs
        SectionOption.NewSongs -> R.string.home_option_new_songs
        SectionOption.SmartPlaylists -> R.string.home_option_smart_playlists
        SectionOption.YourPlaylists -> R.string.home_option_your_playlists
        SectionOption.FavoritePlaylists -> R.string.home_option_favorite_playlists
        SectionOption.RecentPlaylists -> R.string.home_option_recent_playlists
        SectionOption.NewAlbums -> R.string.home_option_new_albums
        SectionOption.RecentAlbums -> R.string.home_option_recent_albums
        SectionOption.FavoriteAlbums -> R.string.home_option_favorite_albums
        SectionOption.RandomAlbums -> R.string.home_option_random_albums
        SectionOption.TopAlbums -> R.string.home_option_top_albums
        SectionOption.TopArtists -> R.string.home_option_top_artists
        SectionOption.FavoriteArtists -> R.string.home_option_favorite_artists
        SectionOption.RecentArtists -> R.string.home_option_recent_artists
        SectionOption.AllStations -> R.string.radio
        SectionOption.FavoriteStations -> R.string.home_option_favorite_stations
        SectionOption.RecentStations -> R.string.home_option_recent_stations
        SectionOption.NewAudiobooks -> R.string.home_option_new_audiobooks
        SectionOption.NewEpisodes -> R.string.home_option_new_episodes
        SectionOption.YourPodcasts -> R.string.home_option_your_podcasts
        SectionOption.Recommendations -> R.string.home_option_recommendations
        SectionOption.Search -> R.string.home_option_search
    }

// The name in the What sheet and the first chip's TalkBack label, where no heading gives the kind:
// "New albums" for the title "New in your library", "All stations" for "Radio".
@get:StringRes
internal val SectionOption.choice: Int
    get() = when (this) {
        SectionOption.NewAlbums -> R.string.home_option_new_albums_choice
        SectionOption.AllStations -> R.string.home_option_all_stations_choice
        SectionOption.PlayedHere -> R.string.home_option_played_here_choice
        SectionOption.Search -> R.string.home_option_search_choice
        else -> title
    }

/** "Your albums" while Recently played falls back to the library's albums. */
@StringRes
internal fun sectionTitle(option: SectionOption, fallback: Boolean): Int =
    if (fallback && (option == SectionOption.Everything || option == SectionOption.PlayedHere)) {
        R.string.home_your_albums
    } else {
        option.title
    }

// The first chip's words after "Show" ("Show your pins", "Zeigt Angeheftetes"): a sentence needs
// other words than a heading or a sheet's name. A row's section says the row's name instead.
@get:StringRes
internal val SectionOption.inSentence: Int
    get() = when (this) {
        SectionOption.Pinned -> R.string.home_sentence_option_pinned
        SectionOption.Everything -> R.string.home_sentence_option_everything
        SectionOption.PlayedHere -> R.string.home_sentence_option_played_here
        SectionOption.ContinueListening -> R.string.home_sentence_option_continue_listening
        SectionOption.RecentSongs -> R.string.home_sentence_option_recent_songs
        SectionOption.FavoriteSongs -> R.string.home_sentence_option_favorite_songs
        SectionOption.TopSongs -> R.string.home_sentence_option_top_songs
        SectionOption.NewSongs -> R.string.home_sentence_option_new_songs
        SectionOption.SmartPlaylists -> R.string.home_sentence_option_smart_playlists
        SectionOption.YourPlaylists -> R.string.home_sentence_option_your_playlists
        SectionOption.FavoritePlaylists -> R.string.home_sentence_option_favorite_playlists
        SectionOption.RecentPlaylists -> R.string.home_sentence_option_recent_playlists
        SectionOption.NewAlbums -> R.string.home_sentence_option_new_albums
        SectionOption.RecentAlbums -> R.string.home_sentence_option_recent_albums
        SectionOption.FavoriteAlbums -> R.string.home_sentence_option_favorite_albums
        SectionOption.RandomAlbums -> R.string.home_sentence_option_random_albums
        SectionOption.TopAlbums -> R.string.home_sentence_option_top_albums
        SectionOption.TopArtists -> R.string.home_sentence_option_top_artists
        SectionOption.FavoriteArtists -> R.string.home_sentence_option_favorite_artists
        SectionOption.RecentArtists -> R.string.home_sentence_option_recent_artists
        SectionOption.AllStations -> R.string.home_sentence_option_all_stations
        SectionOption.FavoriteStations -> R.string.home_sentence_option_favorite_stations
        SectionOption.RecentStations -> R.string.home_sentence_option_recent_stations
        SectionOption.NewAudiobooks -> R.string.home_sentence_option_new_audiobooks
        SectionOption.NewEpisodes -> R.string.home_sentence_option_new_episodes
        SectionOption.YourPodcasts -> R.string.home_sentence_option_your_podcasts
        SectionOption.Recommendations -> R.string.home_sentence_option_recommendations
        SectionOption.Search -> R.string.home_sentence_option_search
    }

// The second chip's words after "as": "as a grid", "als große Cover".
@get:StringRes
internal val SectionLayout.inSentence: Int
    get() = when (this) {
        SectionLayout.Grid -> R.string.home_sentence_layout_grid
        SectionLayout.Small -> R.string.home_sentence_layout_small
        SectionLayout.Row -> R.string.home_sentence_layout_row
        SectionLayout.Big -> R.string.home_sentence_layout_big
        SectionLayout.Cards -> R.string.home_sentence_layout_cards
        SectionLayout.List -> R.string.home_sentence_layout_list
    }

@get:StringRes
internal val SectionLayout.label: Int
    get() = when (this) {
        SectionLayout.Grid -> R.string.home_layout_grid
        SectionLayout.Small -> R.string.home_layout_small
        SectionLayout.Row -> R.string.home_layout_row
        SectionLayout.Big -> R.string.home_layout_big
        SectionLayout.Cards -> R.string.home_layout_cards
        SectionLayout.List -> R.string.home_layout_list
    }

/**
 * The What sheet's groups, each under its label, in the order of Home's own sections; within a group what there is,
 * favourites, recently played, then the kind's own. Books and podcasts share a group, named by what is offered.
 */
internal enum class WhatGroup(@StringRes val label: Int, val options: List<SectionOption>) {
    General(
        R.string.home_group_general,
        listOf(
            SectionOption.Pinned,
            SectionOption.Everything,
            SectionOption.PlayedHere,
            SectionOption.ContinueListening,
            SectionOption.Search,
        ),
    ),
    Songs(
        R.string.search_songs,
        listOf(SectionOption.NewSongs, SectionOption.FavoriteSongs, SectionOption.RecentSongs, SectionOption.TopSongs),
    ),
    Playlists(
        PlaybackR.string.playlists,
        listOf(
            SectionOption.YourPlaylists,
            SectionOption.FavoritePlaylists,
            SectionOption.RecentPlaylists,
            SectionOption.SmartPlaylists,
        ),
    ),
    Albums(
        PlaybackR.string.albums,
        listOf(
            SectionOption.NewAlbums,
            SectionOption.FavoriteAlbums,
            SectionOption.RecentAlbums,
            SectionOption.TopAlbums,
            SectionOption.RandomAlbums,
        ),
    ),
    Artists(
        PlaybackR.string.artists,
        listOf(SectionOption.FavoriteArtists, SectionOption.RecentArtists, SectionOption.TopArtists),
    ),
    Radio(
        R.string.radio,
        listOf(SectionOption.AllStations, SectionOption.FavoriteStations, SectionOption.RecentStations),
    ),
    Spoken(
        R.string.home_group_spoken,
        listOf(SectionOption.NewAudiobooks, SectionOption.NewEpisodes, SectionOption.YourPodcasts),
    ),
}

/** The books and podcasts group is named by what it holds once the others are left out. */
@StringRes
internal fun WhatGroup.label(shown: List<SectionOption>): Int = when {
    this != WhatGroup.Spoken -> label
    shown.all { it.source == SectionSource.Audiobooks } -> PlaybackR.string.audiobooks
    shown.all { it.source == SectionSource.Podcasts } -> PlaybackR.string.podcasts
    else -> label
}

internal fun SectionOption.isOffered(spoken: SpokenWord): Boolean = when {
    this == SectionOption.ContinueListening -> spoken.books || spoken.podcasts
    this == SectionOption.NewEpisodes -> spoken.newEpisodes
    source == SectionSource.Audiobooks -> spoken.books
    source == SectionSource.Podcasts -> spoken.podcasts
    else -> true
}

// The words before each chip of a "%1$s … %2$s" template; text after %2$s is dropped, as the chips
// end their lines.
internal data class Sentence(val before: String, val between: String) {
    companion object {
        fun of(template: String): Sentence {
            val first = template.indexOf(FIRST)
            val second = template.indexOf(SECOND)
            if (first < 0 || second < first) return Sentence("", template.trim())
            return Sentence(
                template.substring(0, first).trim(),
                template.substring(first + FIRST.length, second).trim(),
            )
        }

        private const val FIRST = "%1\$s"
        private const val SECOND = "%2\$s"
    }
}
