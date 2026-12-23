package io.github.hazymorning.amsel.ui.screens.setup

import io.github.hazymorning.amsel.api.MaCommandException
import io.github.hazymorning.amsel.api.MaConnectionException
import io.github.hazymorning.amsel.api.Schema
import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.api.ServerProbe
import io.github.hazymorning.amsel.api.SignInResult
import io.github.hazymorning.amsel.api.isCertificateError
import io.github.hazymorning.amsel.data.FoundServer
import java.io.IOException
import kotlinx.serialization.SerializationException

internal sealed interface ServerCheck {
    data class Ready(val probe: ServerProbe) : ServerCheck

    data class Failed(val error: ServerError) : ServerCheck

    /** The server has no users yet: it must be set up in its web UI first. */
    data object NeedsSetup : ServerCheck
}

internal suspend fun checkServer(address: ServerAddress, probe: suspend (ServerAddress) -> ServerProbe): ServerCheck =
    try {
        val result = probe(address)
        if (Schema.isSupported(result.info.schemaVersion)) {
            ServerCheck.Ready(result)
        } else {
            ServerCheck.Failed(ServerError.TooOld)
        }
    } catch (e: MaCommandException) {
        if (e.isSetupRequired) ServerCheck.NeedsSetup else ServerCheck.Failed(ServerError.Unreachable)
    } catch (e: MaConnectionException) {
        ServerCheck.Failed(if (e.isCertificateError()) ServerError.Certificate else ServerError.Unreachable)
    } catch (e: SerializationException) {
        // Something answered, but not as Music Assistant.
        ServerCheck.Failed(ServerError.Unreachable)
    }

/** A token that cannot be kept counts as a failed sign-in. */
internal suspend fun attempt(block: suspend () -> SignInResult): SignInResult = try {
    block()
} catch (e: IOException) {
    SignInResult.Failed
}

/**
 * Off the home network any DNS may answer for a name: plain http only when typed so, which [ServerError.HttpsFailed]
 * asks for.
 */
internal fun ServerError.of(target: ServerCheckRequest): ServerError =
    if (this == ServerError.Unreachable && "://" !in target.field && target.address.baseUrl.isHttps) {
        ServerError.HttpsFailed
    } else {
        this
    }

internal fun hostOf(address: ServerAddress): String = address.baseUrl.host

internal fun typedForm(address: ServerAddress): String {
    val host = hostOf(address)
    return if (ServerAddress.parse(host) == address) host else address.toString()
}

internal fun FoundServer.toUi(): FoundServerUi = FoundServerUi(info.serverId, info.name, hostOf(address))

internal data class ServerCheckRequest(
    val address: ServerAddress,
    val connectingTo: String,
    val field: String,
    val fromList: Boolean,
)

internal fun FoundServer.target(fromList: Boolean) =
    ServerCheckRequest(address, connectingTo = info.serverId, field = typedForm(address), fromList = fromList)

internal val SignInResult.error: SignInError
    get() = when (this) {
        SignInResult.WrongPassword -> SignInError.WrongPassword
        SignInResult.TooManyAttempts -> SignInError.TooManyAttempts
        SignInResult.AccountDisabled -> SignInError.AccountDisabled
        else -> SignInError.Unreachable
    }
