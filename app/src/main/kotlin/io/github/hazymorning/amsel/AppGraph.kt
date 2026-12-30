package io.github.hazymorning.amsel

import android.content.Context
import android.os.SystemClock
import coil3.ImageLoader
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.Schema
import io.github.hazymorning.amsel.api.itemByUri
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.api.plainHttpOnlyWhen
import io.github.hazymorning.amsel.app.ApkInstaller
import io.github.hazymorning.amsel.app.ArtworkLoader
import io.github.hazymorning.amsel.app.BookmarkStore
import io.github.hazymorning.amsel.app.DownloadController
import io.github.hazymorning.amsel.app.DownloadOfferPolicy
import io.github.hazymorning.amsel.app.FavoritesRepository
import io.github.hazymorning.amsel.app.GroupVolumeController
import io.github.hazymorning.amsel.app.HintController
import io.github.hazymorning.amsel.app.ItemActionController
import io.github.hazymorning.amsel.app.LogStore
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.app.OfferController
import io.github.hazymorning.amsel.app.PlayOnController
import io.github.hazymorning.amsel.app.PlaybackController
import io.github.hazymorning.amsel.app.PlaybackState
import io.github.hazymorning.amsel.app.PlaylistEditor
import io.github.hazymorning.amsel.app.QueueDjController
import io.github.hazymorning.amsel.app.RecentSearchStore
import io.github.hazymorning.amsel.app.ReportController
import io.github.hazymorning.amsel.app.SleepTimerController
import io.github.hazymorning.amsel.app.SpeakerGroupController
import io.github.hazymorning.amsel.app.TipController
import io.github.hazymorning.amsel.app.UpdateController
import io.github.hazymorning.amsel.app.artworkImageLoader
import io.github.hazymorning.amsel.app.listeningPlaces
import io.github.hazymorning.amsel.app.saving
import io.github.hazymorning.amsel.data.AndroidPhoneNetwork
import io.github.hazymorning.amsel.data.DataGraph
import io.github.hazymorning.amsel.data.KeystoreTokenCipher
import io.github.hazymorning.amsel.data.PrefsStore
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.data.TokenCipher
import io.github.hazymorning.amsel.data.unlessStorageFull
import io.github.hazymorning.amsel.playback.DataPlaybackGraph
import io.github.hazymorning.amsel.playback.DownloadService
import io.github.hazymorning.amsel.playback.PlaybackGraph
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.SpokenWord
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import io.github.hazymorning.amsel.widget.OptimisticWidgetActions
import io.github.hazymorning.amsel.widget.PlaybackWidgetSource
import io.github.hazymorning.amsel.widget.WidgetController
import io.github.hazymorning.amsel.widget.WidgetRefreshJobScheduler
import io.github.hazymorning.amsel.widget.WidgetStore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

class AppGraph(context: Context, private val vault: TokenCipher = KeystoreTokenCipher()) {
    private val app = context.applicationContext

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val network: AndroidPhoneNetwork by lazy { AndroidPhoneNetwork(app) }

    fun plainHttpAllowed(): Boolean = network.plainHttpAllowed()

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .pingInterval(20, TimeUnit.SECONDS)
            // An https server redirected to http would carry the token in cleartext, past the local-only guard.
            .followSslRedirects(false)
            .build()
            .plainHttpOnlyWhen(network::plainHttpAllowed)
    }

    val data: DataGraph by lazy {
        DataGraph(app, http, scope, vault, network, startDownloads = { DownloadService.start(app) })
    }

    fun start() {
        log.start(scope, BuildConfig.VERSION_NAME, BuildConfig.DEBUG)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { data.sync.ended.collect { forgetSession() } }
        data.start()
        PlaybackGraph.instance = playbackGraph
        scope.launch { report.noteLastRun() }
        scope.launch { widgets.follow() }
        scope.launch {
            data.prefs.prefs.map { ThemeMode.of(it?.theme) }.distinctUntilChanged().collect { widgets.restyle() }
        }
        scope.launch {
            merge(data.session.foreground, playbackGraph.serviceCreated).first { it }
            sleepTimer.start()
        }
        scope.launch {
            data.session.foreground.first { it }
            hints.start()
            updates.checkAtStart { data.prefs.current().lookForUpdates }
        }
        val places = playing.nowPlaying.listeningPlaces(SystemClock::elapsedRealtime, playing::isYours)
        scope.launch { places.collect(data.home::playing) }
    }

    // The next session may be another user's.
    private suspend fun forgetSession() {
        recentSearches.clear()
        bookmarks.clear()
        widgets.forgetContent()
        imageLoader.memoryCache?.clear()
        withContext(Dispatchers.IO) { unlessStorageFull { imageLoader.diskCache?.clear() } }
    }

    val playbackGraph: DataPlaybackGraph by lazy {
        DataPlaybackGraph(
            app,
            data,
            http,
            BuildConfig.VERSION_NAME,
            scope,
            ArtworkLoader(app, imageLoader, scope),
            heartShown = { playing.heart },
            onHeart = { playing.toggleHeart() },
            nameOf = { playing.nameOf(it) },
        )
    }

    private val log: LogStore by lazy { LogStore(app.filesDir.resolve(LOG_FOLDER)) }

    val report: ReportController by lazy { ReportController(app, data, playbackGraph.phone, log, messages, scope) }

    val messages: MessageController by lazy { MessageController(data.session.foreground) }

    /** Finished after the page is gone, too: a setting is often the last tap before going back. */
    fun saveSetting(write: suspend PrefsStore.() -> Unit) {
        scope.launch { messages.saving(retry = { saveSetting(write) }) { data.prefs.write() } }
    }

    val offers: OfferController by lazy {
        OfferController(
            data.prefs.prefs,
            data.session.foreground,
            setPasses = { kind, passes -> scope.launch { data.prefs.setHintPasses(kind.key, passes) } },
            scope,
        )
    }

    val hints: HintController by lazy {
        HintController(app, data, offers, messages, favorites, playlists, playing, playOn, playback, sleepTimer, scope)
    }

    val favorites: FavoritesRepository by lazy {
        FavoritesRepository(
            data.session.api,
            data.library,
            messages,
            data.session.state,
            data.session.client.events,
            scope,
        )
    }

    val playing: PlaybackState by lazy { PlaybackState(app, data, playbackGraph, mapper, favorites, scope) }

    val widgets: WidgetController by lazy {
        WidgetController(
            app,
            WidgetStore(app.filesDir.resolve(WIDGET_FOLDER)),
            imageLoader,
            scope,
            PlaybackWidgetSource(app, data, playbackGraph, playing),
            OptimisticWidgetActions(app, data, playbackGraph.commands, playing.optimistic, favorites, scope),
            WidgetRefreshJobScheduler(app),
        )
    }

    val playback: PlaybackController by lazy {
        PlaybackController(app, data, playbackGraph, playing, messages, scope)
    }

    val playOn: PlayOnController by lazy {
        PlayOnController(data, playing, playbackGraph, messages, scope, sleepTimer::moved)
    }

    val groups: SpeakerGroupController by lazy {
        SpeakerGroupController(
            data.speakers.players,
            data.speakers.loads,
            playing.speakers,
            playbackGraph.phone.playerId,
            data.speakerAccess.away,
            playing::nameOf,
            messages,
            scope,
            data.session.api::setMembers,
        )
    }

    val speakerVolumes: GroupVolumeController by lazy { GroupVolumeController(data, messages, scope) }

    val playlists: PlaylistEditor by lazy { PlaylistEditor(data.session.api, data.library, mapper, messages, scope) }

    val actions: ItemActionController by lazy {
        ItemActionController(
            app,
            data,
            playbackGraph.target,
            playing,
            playback,
            playlists,
            favorites,
            downloading,
            messages,
            scope,
        )
    }

    val djs: QueueDjController by lazy { QueueDjController(data.extras, messages, scope, nameOf = playing::nameOf) }

    val mapper: UiMapper by lazy { UiMapper { data.session.images } }

    val sleepTimer: SleepTimerController by lazy {
        SleepTimerController(app, data, playing, playbackGraph.local, messages, scope)
    }

    val downloading: DownloadController by lazy { DownloadController(app, data.downloads, data.abs, messages, scope) }

    val downloadOffer: DownloadOfferPolicy by lazy {
        DownloadOfferPolicy(
            playing.nowPlaying,
            data.session.foreground,
            data.downloads.all,
            offered = data.prefs::downloadOffered,
            setOffered = data.prefs::setDownloadOffered,
            itemAt = { uri -> orNullOnFailure { data.session.api.itemByUri(uri) }?.let(mapper::media) },
        )
    }

    val tips: TipController by lazy {
        TipController(data.prefs.prefs, data.session.foreground, data.prefs::setTipSeen, scope)
    }

    val bookmarks: BookmarkStore by lazy { BookmarkStore(app, playing, playback, messages, scope) }
    val recentSearches: RecentSearchStore by lazy { RecentSearchStore(app, scope) }

    val updates: UpdateController by lazy {
        val installer = ApkInstaller(app)
        UpdateController(
            http,
            BuildConfig.VERSION_NAME,
            messages,
            scope,
            data.session.foreground,
            app.cacheDir.resolve(UPDATE_FOLDER),
            installer::isOurs,
            installer::install,
        )
    }

    val spokenWord: Flow<SpokenWord> by lazy {
        combine(data.library.heldTypes, data.session.state) { held, session ->
            val schema = (session as? SessionState.Ready)?.server?.schemaVersion ?: 0
            val podcasts = MediaType.Podcast in held
            SpokenWord(
                MediaType.Audiobook in held,
                podcasts,
                newEpisodes = podcasts && schema >= Schema.LATEST_EPISODES,
            )
        }
    }

    val imageLoader: ImageLoader by lazy { artworkImageLoader(app, http) }
}

private const val LOG_FOLDER = "log"

private const val UPDATE_FOLDER = "update"

private const val WIDGET_FOLDER = "widget"
