package io.github.hazymorning.amsel.ui

import androidx.compose.runtime.Composable
import io.github.hazymorning.amsel.ui.navigation.Navigator
import io.github.hazymorning.amsel.ui.navigation.Route
import io.github.hazymorning.amsel.ui.screens.home.HomeRoute
import io.github.hazymorning.amsel.ui.screens.home.SeeAllRoute
import io.github.hazymorning.amsel.ui.screens.library.LibraryRoute
import io.github.hazymorning.amsel.ui.screens.pages.AlbumRoute
import io.github.hazymorning.amsel.ui.screens.pages.ArtistRoute
import io.github.hazymorning.amsel.ui.screens.pages.AudiobookRoute
import io.github.hazymorning.amsel.ui.screens.pages.PlaylistRoute
import io.github.hazymorning.amsel.ui.screens.pages.PodcastRoute
import io.github.hazymorning.amsel.ui.screens.pages.SimilarSongsRoute
import io.github.hazymorning.amsel.ui.screens.search.SearchRoute
import io.github.hazymorning.amsel.ui.screens.settings.AppearanceRoute
import io.github.hazymorning.amsel.ui.screens.settings.BarRoute
import io.github.hazymorning.amsel.ui.screens.settings.DockRoute
import io.github.hazymorning.amsel.ui.screens.settings.FollowRoute
import io.github.hazymorning.amsel.ui.screens.settings.HintsRoute
import io.github.hazymorning.amsel.ui.screens.settings.LibraryKindsRoute
import io.github.hazymorning.amsel.ui.screens.settings.LicencesRoute
import io.github.hazymorning.amsel.ui.screens.settings.SettingsRoute
import io.github.hazymorning.amsel.ui.screens.settings.SleepTimerRoute
import io.github.hazymorning.amsel.widget.WidgetCssEditorRoute

@Composable
internal fun RouteContent(route: Route, navigator: Navigator) {
    when (route) {
        Route.Home -> HomeRoute(navigator)
        Route.Search -> SearchRoute(navigator)
        Route.Library -> LibraryRoute(navigator)
        is Route.Shelf -> LibraryRoute(navigator, only = route.kind)
        is Route.Album -> AlbumRoute(navigator, route.key)
        is Route.Artist -> ArtistRoute(navigator, route.key)
        is Route.Playlist -> PlaylistRoute(navigator, route.key)
        is Route.Audiobook -> AudiobookRoute(navigator, route.key)
        is Route.Podcast -> PodcastRoute(navigator, route.key)
        is Route.SimilarSongs -> SimilarSongsRoute(navigator, route.key, route.title)
        is Route.SeeAll -> SeeAllRoute(navigator, route.option, title = route.title, section = route.section)
        Route.Settings -> SettingsRoute(navigator)
        Route.SettingsPlace -> SettingsRoute(navigator, asPlace = true)
        Route.Bar -> BarRoute(navigator)
        Route.Dock -> DockRoute(navigator)
        Route.Hints -> HintsRoute(navigator)
        Route.Follow -> FollowRoute(navigator)
        Route.LibraryKinds -> LibraryKindsRoute(navigator)
        Route.HomeEdit -> HomeRoute(navigator, editOnly = true)
        Route.Appearance -> AppearanceRoute(navigator)
        Route.WidgetCssEditor -> WidgetCssEditorRoute(navigator)
        Route.SleepTimer -> SleepTimerRoute(navigator)
        Route.Licences -> LicencesRoute(navigator)
        is Route.Again -> RouteContent(route.route, navigator)
    }
}
