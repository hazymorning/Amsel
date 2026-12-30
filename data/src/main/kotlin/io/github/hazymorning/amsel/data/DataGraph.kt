package io.github.hazymorning.amsel.data

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import io.github.hazymorning.amsel.api.itemByUri
import io.github.hazymorning.amsel.api.savePlace
import io.github.hazymorning.amsel.data.downloads.AbsClient
import io.github.hazymorning.amsel.data.downloads.DownloadRepository
import io.github.hazymorning.amsel.data.downloads.DownloadStore
import io.github.hazymorning.amsel.data.downloads.PrefsAbsAccountStore
import io.github.hazymorning.amsel.data.home.HomeLayoutStore
import io.github.hazymorning.amsel.data.home.HomeRepository
import io.github.hazymorning.amsel.data.home.ServerSectionLoader
import io.github.hazymorning.amsel.data.library.LibraryRepository
import io.github.hazymorning.amsel.data.library.openLibraryDb
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private val Context.homeStore: DataStore<Preferences> by preferencesDataStore(
    name = "home",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class DataGraph(
    context: Context,
    http: OkHttpClient,
    private val scope: CoroutineScope,
    vault: TokenCipher,
    val network: AndroidPhoneNetwork,
    startDownloads: () -> Unit,
) {
    private val app = context.applicationContext
    val prefs = PrefsStore(app, scope)
    val session: Session = Session(
        prefs,
        vault,
        http,
        scope,
        "Amsel (${Build.MODEL})",
        network,
        speakerAccess = { speakerAccess.check(it) },
    )
    val discovery = ServerDiscovery(app, http)
    private val db by lazy { openLibraryDb(app) }
    val library by lazy {
        LibraryRepository(db.dao(), session.api, userId = { session.user.value?.userId })
    }
    val speakers = SpeakerRepository(session.api, SystemClock::elapsedRealtime, scope)
    val groups = GroupMembership(session.api, speakers)
    private val homeNetwork = HomeNetworkDetector(
        network.locals,
        session.client.state,
        session.reading,
        prefs.prefs.map { it?.serverId }.stateIn(scope, SharingStarted.Eagerly, null),
        session.foreground,
        discovery::announcedOn,
        scope,
    )
    val speakerAccess: SpeakerAccessController =
        SpeakerAccessController(prefs, homeNetwork, groups, session.foreground, scope)
    val pausedPlaces = PausedPlaceCheck(
        session.client.events,
        { session.user.value?.userId },
        { speakers.queues.value[it]?.queue?.restingPlace() },
        scope,
    ) { item, name, seconds, queueId -> session.api.savePlace(item, name, seconds, queueId) }
    val queueOwners = QueueOwnerTracker(session.client.events, scope)
    val extras = ExtrasRepository(session.api)

    val abs = AbsClient(http, PrefsAbsAccountStore(prefs, vault, scope), reachesHome = session::reachesHome)

    val downloads by lazy {
        DownloadRepository(
            abs,
            DownloadStore(File(app.noBackupFilesDir, "downloads")),
            network,
            prefs.prefs.map { it?.downloadOnWifi ?: true }.stateIn(scope, SharingStarted.Eagerly, true),
            itemAt = { session.api.itemByUri(it) },
            onWork = startDownloads,
        )
    }

    val pages = PageCache(File(app.cacheDir, "pages")) { prefs.current().serverId }

    private val speakerInUse = combine(prefs.prefs, speakerAccess.away) { prefs, away ->
        prefs?.speakerId?.takeUnless { away == true } ?: prefs?.phonePlayerId
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val home = HomeRepository(
        ServerSectionLoader(session.api, { library }, { speakerInUse.value }),
        HomeLayoutStore(app.homeStore),
        File(app.filesDir, "home.json"),
        serverIds = prefs.prefs.filterNotNull().map { it.serverId },
        scope = scope,
        speakers = speakerInUse,
    )

    val sync = SyncController(
        session,
        speakers,
        extras,
        { library },
        home,
        scope,
        forgetServer = {
            pages.clear()
            // Downloads are that server's items, keyed by its uris; the Audiobookshelf account was signed in for them.
            downloads.clear()
            unlessStorageFull { abs.signOut() }
        },
    )

    fun start() {
        // Android Auto needs the connection, not Home's snapshot.
        scope.launch { home.load() }
        scope.launch { session.restore() }
        pausedPlaces.start()
        queueOwners.start()
        sync.start()
        scope.launch(Dispatchers.IO) {
            downloads.load()
            session.foreground.filter { it }.collect { downloads.resume() }
        }
    }
}
