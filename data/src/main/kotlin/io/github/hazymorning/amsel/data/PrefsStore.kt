package io.github.hazymorning.amsel.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

// A corrupt file starts over (Setup again) instead of failing every launch.
private val Context.store: DataStore<Preferences> by preferencesDataStore(
    name = "amsel",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class PrefsStore(context: Context, scope: CoroutineScope) {
    private val store = context.applicationContext.store
    private val stored = store.data.map { p ->
        val unset = Prefs()
        Prefs(
            serverUrl = p[SERVER_URL],
            serverId = p[SERVER_ID],
            serverName = p[SERVER_NAME],
            theme = p[THEME] ?: unset.theme,
            speakerId = p[SPEAKER],
            speakerName = p[SPEAKER_NAME],
            phonePlayerId = p[PHONE_PLAYER],
            sealedToken = p[TOKEN],
            sleepMinutes = p[SLEEP_MINUTES] ?: unset.sleepMinutes,
            sleepFadeSec = p[SLEEP_FADE] ?: unset.sleepFadeSec,
            sleepShake = p[SLEEP_SHAKE] ?: unset.sleepShake,
            sleepOnPlay = p[SLEEP_ON_PLAY] ?: unset.sleepOnPlay,
            followPlaying = p[FOLLOW_PLAYING] ?: unset.followPlaying,
            followSkipped = p[FOLLOW_SKIPPED].orEmpty(),
            speakersFromAway = p[SPEAKERS_FROM_AWAY] ?: unset.speakersFromAway,
            volumeLimit = p[VOLUME_LIMIT] ?: unset.volumeLimit,
            askBeforePlaying = p[ASK_BEFORE_PLAYING] ?: unset.askBeforePlaying,
            lookForUpdates = p[LOOK_FOR_UPDATES] ?: unset.lookForUpdates,
            downloadOnWifi = p[DOWNLOAD_ON_WIFI] ?: unset.downloadOnWifi,
            absUrl = p[ABS_URL],
            absUser = p[ABS_USER],
            absLastUrl = p[ABS_LAST_URL],
            absLastUser = p[ABS_LAST_USER],
            tipsSeen = p[TIPS_SEEN].orEmpty(),
            tipRestDay = p[TIP_REST_DAY],
            hintPasses = p.lines(HINT_PASSES).mapNotNull { line ->
                line.substringAfter('=').toIntOrNull()?.let { line.substringBefore('=') to it }
            }.toMap(),
            homeSpeakerId = p[HOME_SPEAKER],
            lastPlaylistKey = p[LAST_PLAYLIST],
            sleepOfferedAt = p[SLEEP_OFFERED_AT],
            barPlaces = p.ids(BAR_PLACES),
            dockControls = p.ids(DOCK_CONTROLS),
            libraryKinds = p.ids(LIBRARY_KINDS),
            hintsOff = p[HINTS_OFF].orEmpty(),
        )
    }

    val prefs: StateFlow<Prefs?> = stored.stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun current(): Prefs = stored.first()

    suspend fun saveServer(url: String, id: String, name: String?, sealedToken: String) {
        store.edit {
            // A speaker id belongs to its server.
            if (it[SERVER_ID] != id) {
                it.remove(SPEAKER)
                it.remove(SPEAKER_NAME)
            }
            it[SERVER_URL] = url
            it[SERVER_ID] = id
            it.put(SERVER_NAME, name)
            it[TOKEN] = sealedToken
        }
    }

    suspend fun saveServerName(name: String?) = save(SERVER_NAME, name)

    suspend fun saveToken(sealedToken: String) = save(TOKEN, sealedToken)

    suspend fun clearToken() = save(TOKEN, null)

    suspend fun checkedNetwork(): String? = store.data.first()[CHECKED_NETWORK]

    suspend fun saveCheckedNetwork(text: String?) = save(CHECKED_NETWORK, text)

    suspend fun setTheme(theme: String) = save(THEME, theme)

    suspend fun setBarPlaces(ids: List<String>) = save(BAR_PLACES, ids.joinToString(","))

    suspend fun setDockControls(ids: List<String>) = save(DOCK_CONTROLS, ids.joinToString(","))

    suspend fun setLibraryKinds(ids: List<String>) = save(LIBRARY_KINDS, ids.joinToString(","))

    suspend fun setHintsOff(kinds: Set<String>) = save(HINTS_OFF, kinds)

    suspend fun setSleepMinutes(minutes: Int) = remember { it[SLEEP_MINUTES] = minutes }

    suspend fun setSleepFade(seconds: Int) = save(SLEEP_FADE, seconds)

    suspend fun setVolumeLimit(level: Int) = save(VOLUME_LIMIT, level)

    suspend fun setAskBeforePlaying(on: Boolean) = save(ASK_BEFORE_PLAYING, on)

    suspend fun setSleepShake(on: Boolean) = save(SLEEP_SHAKE, on)

    suspend fun setSleepOnPlay(on: Boolean) = save(SLEEP_ON_PLAY, on)

    suspend fun setFollowPlaying(on: Boolean) {
        store.edit {
            it[FOLLOW_PLAYING] = on
            if (on) it.remove(FOLLOW_SKIPPED)
        }
    }

    suspend fun setFollowSkipped(ids: Set<String>) = save(FOLLOW_SKIPPED, ids)

    suspend fun setSpeakersFromAway(on: Boolean) = save(SPEAKERS_FROM_AWAY, on)

    suspend fun setLookForUpdates(on: Boolean) = save(LOOK_FOR_UPDATES, on)

    suspend fun setSpeaker(id: String?, name: String? = null) {
        store.edit {
            it.put(SPEAKER, id)
            it.put(SPEAKER_NAME, name.takeIf { id != null })
        }
    }

    suspend fun setPhonePlayerId(id: String) = remember { it[PHONE_PLAYER] = id }

    suspend fun setDownloadOnWifi(on: Boolean) = save(DOWNLOAD_ON_WIFI, on)

    /** Sealed; kept out of [Prefs], which screens read. */
    suspend fun absToken(): String? = store.data.first()[ABS_TOKEN]

    suspend fun saveAbs(url: String, user: String, sealedToken: String) {
        store.edit {
            it[ABS_URL] = url
            it[ABS_USER] = user
            it[ABS_TOKEN] = sealedToken
            it[ABS_LAST_URL] = url
            it[ABS_LAST_USER] = user
        }
    }

    suspend fun saveAbsToken(sealedToken: String) = save(ABS_TOKEN, sealedToken)

    suspend fun clearAbs() {
        store.edit {
            it.remove(ABS_URL)
            it.remove(ABS_USER)
            it.remove(ABS_TOKEN)
        }
    }

    suspend fun downloadOffered(uri: String): Boolean = uri in store.data.first().lines(DOWNLOADS_OFFERED)

    suspend fun setDownloadOffered(uri: String) = remember {
        val offered = it.lines(DOWNLOADS_OFFERED) - uri + uri
        it[DOWNLOADS_OFFERED] = offered.takeLast(OFFERS_KEPT).joinToString("\n")
    }

    /** [passes] in a row; 0 once the hint is taken. */
    suspend fun setHintPasses(kind: String, passes: Int) = remember {
        val others = it.lines(HINT_PASSES).filterNot { line -> line.startsWith("$kind=") }
        it[HINT_PASSES] = (others + "$kind=$passes").joinToString("\n")
    }

    suspend fun setHomeSpeaker(id: String) = remember { it[HOME_SPEAKER] = id }

    suspend fun setLastPlaylist(key: String) = remember { it[LAST_PLAYLIST] = key }

    suspend fun setSleepOffered(atMs: Long) = remember { it[SLEEP_OFFERED_AT] = atMs }

    /** With a [restDay], no other tip is shown on that day. */
    suspend fun setTipSeen(id: String, restDay: Long?) = remember {
        it[TIPS_SEEN] = it[TIPS_SEEN].orEmpty() + id
        if (restDay != null) it[TIP_REST_DAY] = restDay
    }

    private suspend fun <T : Any> save(key: Preferences.Key<T>, value: T?) {
        store.edit { it.put(key, value) }
    }

    /** For what nobody asked to be kept. */
    private suspend fun remember(change: (MutablePreferences) -> Unit) = unlessStorageFull { store.edit(change) }

    private fun <T : Any> MutablePreferences.put(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else this[key] = value
    }

    private fun Preferences.ids(key: Preferences.Key<String>) = this[key]?.split(',')?.filter { it.isNotBlank() }

    private fun Preferences.lines(key: Preferences.Key<String>) = this[key].orEmpty().lines().filter { it.isNotEmpty() }

    private companion object {
        // More than any user has in progress; the oldest are dropped.
        const val OFFERS_KEPT = 300
        val DOWNLOADS_OFFERED = stringPreferencesKey("downloads_offered")
        val SERVER_URL = stringPreferencesKey("server_url")
        val SERVER_ID = stringPreferencesKey("server_id")
        val SERVER_NAME = stringPreferencesKey("server_name")
        val THEME = stringPreferencesKey("theme")
        val BAR_PLACES = stringPreferencesKey("bar_places")
        val DOCK_CONTROLS = stringPreferencesKey("dock_controls")
        val LIBRARY_KINDS = stringPreferencesKey("library_kinds")
        val HINTS_OFF = stringSetPreferencesKey("hints_off")
        val SPEAKER = stringPreferencesKey("speaker_id")
        val SPEAKER_NAME = stringPreferencesKey("speaker_name")
        val PHONE_PLAYER = stringPreferencesKey("phone_client_id")
        val TOKEN = stringPreferencesKey("token")
        val CHECKED_NETWORK = stringPreferencesKey("checked_network")
        val SLEEP_MINUTES = intPreferencesKey("sleep_minutes")
        val SLEEP_FADE = intPreferencesKey("sleep_fade")
        val SLEEP_SHAKE = booleanPreferencesKey("sleep_shake")
        val SLEEP_ON_PLAY = booleanPreferencesKey("sleep_on_play")
        val FOLLOW_PLAYING = booleanPreferencesKey("follow_playing")
        val FOLLOW_SKIPPED = stringSetPreferencesKey("follow_skipped")
        val SPEAKERS_FROM_AWAY = booleanPreferencesKey("speakers_from_away")
        val VOLUME_LIMIT = intPreferencesKey("volume_limit")
        val ASK_BEFORE_PLAYING = booleanPreferencesKey("ask_before_playing")
        val LOOK_FOR_UPDATES = booleanPreferencesKey("look_for_updates")
        val DOWNLOAD_ON_WIFI = booleanPreferencesKey("download_on_wifi")
        val ABS_URL = stringPreferencesKey("abs_url")
        val ABS_USER = stringPreferencesKey("abs_user")
        val ABS_LAST_URL = stringPreferencesKey("abs_last_url")
        val ABS_LAST_USER = stringPreferencesKey("abs_last_user")
        val ABS_TOKEN = stringPreferencesKey("abs_token")
        val TIPS_SEEN = stringSetPreferencesKey("tips_seen")
        val TIP_REST_DAY = longPreferencesKey("tip_rest_day")
        val HINT_PASSES = stringPreferencesKey("hint_passes")
        val HOME_SPEAKER = stringPreferencesKey("home_speaker_id")
        val LAST_PLAYLIST = stringPreferencesKey("last_playlist")
        val SLEEP_OFFERED_AT = longPreferencesKey("sleep_offered_at")
    }
}
