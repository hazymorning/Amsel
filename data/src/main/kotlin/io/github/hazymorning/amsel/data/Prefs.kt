package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.data.downloads.AbsAccount

data class Prefs(
    val serverUrl: String? = null,
    val serverId: String? = null,
    val serverName: String? = null,
    /** "system", "light" or "dark". */
    val theme: String = "system",
    /** Null means This phone. */
    val speakerId: String? = null,
    /** Shown until the server lists the speaker again. */
    val speakerName: String? = null,
    /** This phone's player id: its Sendspin public key. */
    val phonePlayerId: String? = null,
    val sealedToken: String? = null,
    val sleepMinutes: Int = 30,
    /** 0 for no fade. */
    val sleepFadeSec: Int = 30,
    val sleepShake: Boolean = true,
    /** Each start of playback sets the sleep timer to [sleepMinutes]. */
    val sleepOnPlay: Boolean = false,
    /** Opening the app selects the speaker that plays (a group's leader), else This phone. */
    val followPlaying: Boolean = false,
    /** Speakers [followPlaying] leaves out; empty means it follows every one. */
    val followSkipped: Set<String> = emptySet(),
    /** The speakers obey this phone from anywhere, not only at home. */
    val speakersFromAway: Boolean = false,
    /** Above this level a volume change needs a confirmation; 0 for no limit. */
    val volumeLimit: Int = 0,
    /** On Home a station, a song or an episode is first offered in a bar, not played at the first tap. */
    val askBeforePlaying: Boolean = true,
    val lookForUpdates: Boolean = false,
    /** Any unmetered network counts as Wi-Fi. */
    val downloadOnWifi: Boolean = true,
    val absUrl: String? = null,
    val absUser: String? = null,
    /** Kept after signing out, for the next sign-in. */
    val absLastUrl: String? = null,
    val absLastUser: String? = null,
    val tipsSeen: Set<String> = emptySet(),
    /** An epoch day on which no further tip is shown. */
    val tipRestDay: Long? = null,
    /** Times in a row each kind of hint went untaken; at three it is not shown again. */
    val hintPasses: Map<String, Int> = emptyMap(),
    /** The last speaker picked other than This phone, to return to at home. */
    val homeSpeakerId: String? = null,
    val lastPlaylistKey: String? = null,
    /** Epoch ms; the sleep timer is offered once a night. */
    val sleepOfferedAt: Long? = null,
    /** Null for the default bar. */
    val barPlaces: List<String>? = null,
    /** The mini player's controls in order, left-out ones marked; null for the defaults. */
    val dockControls: List<String>? = null,
    /** The Library's chips in order, left-out ones marked; null for the defaults. */
    val libraryKinds: List<String>? = null,
    val hintsOff: Set<String> = emptySet(),
)

fun Prefs.lastAbsAccount(): AbsAccount? = absLastUrl?.let { AbsAccount(it, absLastUser.orEmpty()) }

/** In [Prefs.hintsOff], turns every hint off. */
const val HINTS_ALL = "all"
