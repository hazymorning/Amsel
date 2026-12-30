package io.github.hazymorning.amsel.playback

import android.content.Context
import android.os.Build
import android.provider.Settings
import io.github.hazymorning.amsel.api.ConnectionState
import io.github.hazymorning.amsel.api.Player
import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.api.localCleartext
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.music_assistant.sendspin.SendspinPlayer
import io.music_assistant.sendspin.android.AndroidDecoderFactory
import io.music_assistant.sendspin.android.AudioTrackSink
import io.music_assistant.sendspin.android.ElapsedRealtimeClock
import io.music_assistant.sendspin.android.SharedPreferencesSendspinKeyStore
import io.music_assistant.sendspin.android.sendspinAudioDispatcher
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioPhase
import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.DeviceInfo
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SendspinDeps
import io.music_assistant.sendspin.api.SendspinPlayer
import io.music_assistant.sendspin.api.WireVersion
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

internal fun sendspinPlayer(
    app: Context,
    okHttp: OkHttpClient,
    config: StateFlow<LocalPlayerConfig?>,
    mayJoin: StateFlow<Boolean>,
    approvePairing: suspend (String) -> Unit,
    versionName: String,
    scope: CoroutineScope,
): SendspinPlayer {
    val overTls = { (config.value?.endpoint as? Endpoint.WebSocket)?.url?.startsWith("wss:") == true }
    return SendspinPlayer(
        config = config,
        deps = SendspinDeps(
            sink = AudioTrackSink(app, ElapsedRealtimeClock),
            decoders = AndroidDecoderFactory(),
            keyStore = SharedPreferencesSendspinKeyStore(app),
            httpClient = HttpClient(
                OkHttp.create {
                    preconfigured = okHttp.newBuilder().pingInterval(5, TimeUnit.SECONDS).build()
                        .localCleartext { !overTls() }
                },
            ),
            online = mayJoin,
            approvePairing = approvePairing,
            audioDispatcher = sendspinAudioDispatcher(),
            // Passes the server's built-in app-player check (silent pairing) without claiming to
            // be the official app.
            deviceInfo = DeviceInfo(
                productName = "Mobile Application",
                manufacturer = "Amsel",
                softwareVersion = versionName,
            ),
            clock = ElapsedRealtimeClock,
        ),
        scope = scope,
    )
}

/** On a [metered] network Opus first: a fraction of FLAC's data. */
internal fun sendspinConfig(
    address: ServerAddress,
    token: String,
    server: ServerInfo,
    deviceName: String,
    metered: Boolean,
) = LocalPlayerConfig(
    endpoint = Endpoint.WebSocket(address.sendspinUrl, wireVersionFor(server), token),
    deviceName = deviceName,
    codecPreference = if (metered) OPUS_FIRST else FLAC_FIRST,
    bitDepth = 16,
    bufferSeconds = 10,
    userDelayMs = 0,
)

private val FLAC_FIRST = listOf(AudioCodec.FLAC, AudioCodec.OPUS)
private val OPUS_FIRST = listOf(AudioCodec.OPUS, AudioCodec.FLAC)

internal fun deviceName(app: Context): String =
    Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
        ?: Build.MODEL

/** While the control socket reconnects, Sendspin keeps the [last] server, so a Wi-Fi blip does not stop the audio. */
internal fun sendspinServer(wanted: Boolean, connection: ConnectionState, last: ServerInfo?): ServerInfo? = when {
    !wanted -> null
    connection is ConnectionState.Connected -> connection.server
    connection is ConnectionState.Connecting || connection is ConnectionState.Offline -> last
    else -> null
}

/**
 * In the log's words; null lets it join. It needs the control socket for its pairing and every command. Its first frame
 * is the token: over plain http that goes out only [here], on the network where the server was last checked, as on
 * another one it could reach whatever answers at a home address.
 */
internal fun joinWaitsFor(
    online: Boolean,
    connection: ConnectionState,
    address: ServerAddress?,
    here: Boolean,
): String? = when {
    !online -> "a network"
    connection !is ConnectionState.Connected -> "the connection"
    !here && address?.baseUrl?.isHttps != true -> "the server's check on this network"
    else -> null
}

/** For the log. */
internal fun nameOf(sendspin: PlayerState): String = when (sendspin) {
    PlayerState.Disabled -> "off"
    is PlayerState.Connecting -> "connecting"
    is PlayerState.Connected -> "connected, " + nameOf(sendspin.audio)
    is PlayerState.Reconnecting -> "reconnecting, " + nameOf(sendspin.audio)
    is PlayerState.Failed -> "failed: ${sendspin.cause}"
}

private fun nameOf(audio: AudioStatus): String =
    audio.phase.name.lowercase() + if (audio.starved) " without audio" else ""

internal fun awakeFor(state: PlayerState, was: Boolean): Boolean = when (state) {
    is PlayerState.Connected -> state.audio.phase != AudioPhase.Idle
    is PlayerState.Reconnecting -> state.audio.phase != AudioPhase.Idle && !state.audio.starved
    is PlayerState.Connecting -> was
    else -> false
}

/**
 * The server lists a phone that left as unavailable, refusing commands, until it registers the player again after the
 * client is back.
 */
internal fun joinedId(sendspin: PlayerState, players: Map<String, Player>, gone: Set<String>): String? {
    refusal(sendspin)?.let { throw it }
    val connected = (sendspin as? PlayerState.Connected)?.playerId
    return connected?.takeIf { players[it]?.available == true && it !in gone }
}

/** Once the client has given up: it tries again only when restarted. */
internal fun refusal(sendspin: PlayerState): PhoneNotReadyException? =
    (sendspin as? PlayerState.Failed)?.let { PhoneNotReadyException(refused = it.cause != FailureCause.SetupFailed) }

internal fun wireVersionFor(server: ServerInfo): WireVersion {
    if (server.schemaVersion >= 96) return WireVersion.SPEC_1_0
    val patch = Regex("""^2\.10\.(\d+)""").find(server.serverVersion)?.groupValues?.get(1)?.toIntOrNull()
    return if (patch != null && patch >= 7) WireVersion.SPEC_1_0 else WireVersion.LEGACY_9
}
