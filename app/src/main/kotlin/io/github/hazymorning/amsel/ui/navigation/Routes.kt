package io.github.hazymorning.amsel.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.Offer
import io.github.hazymorning.amsel.app.OfferController
import io.github.hazymorning.amsel.app.PlaybackState
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.playback.R as PlaybackR
import io.github.hazymorning.amsel.ui.LocalOpenNowPlaying
import io.github.hazymorning.amsel.ui.components.click
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.screens.library.LibraryKind
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey {
    @Serializable data object Home : Route

    @Serializable data object Search : Route

    @Serializable data object Library : Route

    @Serializable data class Shelf(val kind: LibraryKind) : Route

    @Serializable data class Album(val key: String) : Route

    @Serializable data class Artist(val key: String) : Route

    @Serializable data class Playlist(val key: String) : Route

    @Serializable data class Audiobook(val key: String) : Route

    @Serializable data class Podcast(val key: String) : Route

    @Serializable data class SimilarSongs(val key: String, val title: String) : Route

    @Serializable
    data class SeeAll(val option: SectionOption, val title: String? = null, val section: String? = null) : Route

    @Serializable data object Settings : Route

    @Serializable data object SettingsPlace : Route

    @Serializable data object Bar : Route

    @Serializable data object Dock : Route

    @Serializable data object Hints : Route

    @Serializable data object Follow : Route

    @Serializable data object LibraryKinds : Route

    @Serializable data object HomeEdit : Route

    @Serializable data object Appearance : Route

    @Serializable data object WidgetCssEditor : Route

    @Serializable data object SleepTimer : Route

    @Serializable data object Licences : Route

    @Serializable data class Again(val route: Route, val visit: Int) : Route

    val page: Route get() = if (this is Again) route else this
}

enum class Tab(
    val root: Route,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
) {
    Home(Route.Home, R.string.tab_home, R.drawable.ic_home, R.drawable.ic_home_selected),
    Search(Route.Search, R.string.search, R.drawable.ic_search, R.drawable.ic_search_selected),
    Library(Route.Library, PlaybackR.string.library, R.drawable.ic_library, R.drawable.ic_library_selected),
    Playlists(LibraryKind.Playlists, R.drawable.ic_playlist_selected),
    Albums(LibraryKind.Albums, R.drawable.ic_album_selected),
    Artists(LibraryKind.Artists, R.drawable.ic_artist_selected),
    Radio(LibraryKind.Radio, R.drawable.ic_radio_selected),
    Audiobooks(LibraryKind.Audiobooks, R.drawable.ic_audiobook_selected),
    Podcasts(LibraryKind.Podcasts, R.drawable.ic_podcast_selected),
    Settings(Route.SettingsPlace, R.string.settings, R.drawable.ic_settings, R.drawable.ic_settings_selected),
    ;

    constructor(kind: LibraryKind, @DrawableRes selectedIcon: Int) :
        this(Route.Shelf(kind), kind.label, kind.icon, selectedIcon)
}

class Navigator(private val stack: NavBackStack<NavKey>, private val closePlayer: () -> Unit) {
    fun open(route: Route) {
        closePlayer()
        val pages = stack.map { (it as? Route)?.page }
        if (pages.lastOrNull() == route) return
        val earlier = pages.count { it == route }
        stack.add(if (earlier == 0) route else Route.Again(route, earlier))
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
}

fun Navigator.openMedia(item: MediaUi) {
    when (item.kind) {
        MediaKind.Album -> open(Route.Album(item.key))
        MediaKind.Artist -> open(Route.Artist(item.key))
        MediaKind.Playlist -> open(Route.Playlist(item.key))
        MediaKind.Audiobook -> open(Route.Audiobook(item.key))
        MediaKind.Podcast -> open(Route.Podcast(item.key))
        MediaKind.Track, MediaKind.Radio, MediaKind.Episode -> Unit
    }
}

/**
 * Opens Now Playing when the item already plays. With [asks], an item not playing right now is first offered in a bar
 * over the dock, unless the person turned that off.
 */
@Composable
fun rememberResume(asks: Boolean): (MediaUi) -> Unit {
    val openPlayer = LocalOpenNowPlaying.current
    val graph = LocalContext.current.graph
    val haptics = LocalHapticFeedback.current
    return remember(graph, openPlayer, asks, haptics) {
        { item ->
            val resume = { if (graph.playback.resume(item.key, item.title)) openPlayer() }
            if (asks && graph.asksBeforePlaying && !graph.playing.plays(item.key)) {
                graph.offers.offerOrTake(item.offer(R.string.resume, resume), haptics)
            } else {
                resume()
            }
        }
    }
}

/** A station or a song plays and an episode resumes on tap; anything else goes to [openMedia]. */
@Composable
fun rememberOpenItem(navigator: Navigator): (MediaUi) -> Unit {
    val open = rememberOpenInList(navigator)
    return remember(open) { { item -> open(item, emptyList()) } }
}

/** For an item [listed] with others: a song plays on through the songs after it there. */
@Composable
fun rememberOpenInList(navigator: Navigator, asks: Boolean = false): (MediaUi, List<MediaUi>) -> Unit {
    val resume = rememberResume(asks)
    val graph = LocalContext.current.graph
    val openPlayer = LocalOpenNowPlaying.current
    val haptics = LocalHapticFeedback.current
    return remember(navigator, graph, resume, haptics, asks, openPlayer) {
        { item, listed ->
            val offers = asks && graph.asksBeforePlaying
            when (item.kind) {
                MediaKind.Episode -> {
                    if (!offers) haptics.click()
                    resume(item)
                }

                MediaKind.Radio, MediaKind.Track -> {
                    val keys = if (item.kind == MediaKind.Track) songsFrom(item, listed) else listOf(item.key)
                    val play = { graph.playback.play(keys, title = item.title) }
                    when {
                        asks && graph.playing.plays(item.key) -> openPlayer()

                        offers -> graph.offers.offerOrTake(item.offer(R.string.play, play), haptics)

                        else -> {
                            haptics.click()
                            play()
                        }
                    }
                }

                else -> navigator.openMedia(item)
            }
        }
    }
}

/** As an album plays on from the song tapped. */
internal fun songsFrom(item: MediaUi, listed: List<MediaUi>): List<String> {
    val at = listed.indexOfFirst { it.key == item.key }
    if (at < 0) return listOf(item.key)
    return listed.drop(at).filter { it.kind == MediaKind.Track }.map { it.key }.distinct()
}

private fun OfferController.offerOrTake(offer: Offer, haptics: HapticFeedback) {
    if (takes(offer)) haptics.click()
    offer(offer)
}

private fun MediaUi.offer(@StringRes button: Int, take: () -> Unit) =
    Offer(title, button, art, kind, tapped = key, take = take)

private val AppGraph.asksBeforePlaying: Boolean get() = data.prefs.prefs.value?.askBeforePlaying != false

private fun PlaybackState.plays(key: String): Boolean = nowPlaying.value?.let { it.key == key && it.isPlaying } == true
