package io.github.hazymorning.amsel.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

@Serializable
public data class MaUser(
    @SerialName("user_id") val userId: String,
    val username: String,
    @SerialName("display_name") val displayName: String? = null,
    val role: String = "user",
) {
    public val shownName: String get() = displayName?.takeIf { it.isNotBlank() } ?: username
}

@Serializable
public data class AuthProvider(@SerialName("provider_type") val providerType: String)

public data class ServerProbe(val info: ServerInfo, val providers: List<AuthProvider>) {
    public val offersHomeAssistant: Boolean get() = providers.any { it.providerType == "homeassistant" }
}

public sealed interface SignInResult {
    public data class Success(val token: String) : SignInResult

    public data object WrongPassword : SignInResult

    public data object TooManyAttempts : SignInResult

    public data object AccountDisabled : SignInResult

    public data object Failed : SignInResult
}

/** localhost is always a trusted return URL, so the server shows no consent page. */
public const val HA_RETURN_URL: String = "http://localhost/amsel-auth"

public class MaAuth(private val http: OkHttpClient) {
    public suspend fun probe(address: ServerAddress): ServerProbe = connected(address) { info ->
        val providers = try {
            (call("auth/providers") as? JsonArray).orEmpty().map {
                MaJson.decodeFromJsonElement(AuthProvider.serializer(), it)
            }
        } catch (e: MaCommandException) {
            // Only a server too old for the app lacks the command, and its schema says so.
            if (e.isSetupRequired) throw e else emptyList()
        }
        ServerProbe(info, providers)
    }

    public suspend fun serverAt(address: ServerAddress): ServerInfo = connected(address) { it }

    /**
     * The server runs the OAuth exchange and sends the browser to [HA_RETURN_URL] with the session token as `code`.
     * Null when the server cannot offer it now.
     */
    public suspend fun homeAssistantUrl(address: ServerAddress): String? = orNullOnFailure {
        connected(address) {
            val args = buildJsonObject {
                put("provider_id", "homeassistant")
                put("return_url", HA_RETURN_URL)
            }
            call("auth/authorization_url", args)["authorization_url"].text()
        }
    }

    /** The password goes only to the server whose first frame names [serverId]. */
    public suspend fun signIn(
        address: ServerAddress,
        serverId: String,
        username: String,
        password: String,
        deviceName: String,
    ): SignInResult = signInAt(address, serverId) {
        val login = call(
            "auth/login",
            buildJsonObject {
                put("username", username)
                put("password", password)
                put("device_name", deviceName)
            },
        ) as? JsonObject ?: return@signInAt SignInResult.Failed
        val accessToken = login["access_token"].text()
        if (login["success"].flag() && accessToken != null) exchange(accessToken, deviceName) else refusal(login)
    }

    /** A session token for a long-lived one, only at the server whose first frame names [serverId]. */
    public suspend fun exchangeToken(
        address: ServerAddress,
        serverId: String,
        accessToken: String,
        deviceName: String,
    ): SignInResult = signInAt(address, serverId) { exchange(accessToken, deviceName) }

    private suspend fun signInAt(
        address: ServerAddress,
        serverId: String,
        signIn: suspend MaSocket.() -> SignInResult,
    ): SignInResult = orNullOnFailure {
        connected(address) { info -> if (info.serverId == serverId) signIn() else SignInResult.Failed }
    } ?: SignInResult.Failed

    private suspend fun <T> connected(address: ServerAddress, block: suspend MaSocket.(ServerInfo) -> T): T {
        val socket = MaSocket(http, address)
        try {
            return socket.block(socket.open())
        } finally {
            socket.close()
        }
    }

    private suspend fun MaSocket.exchange(accessToken: String, deviceName: String): SignInResult {
        val send: CommandSender = { command, args -> call(command, args) }
        authenticate(this, accessToken)
        val longLived = try {
            createToken(send, deviceName)
        } catch (e: MaCommandException) {
            // A guest cannot create a long-lived token (error 22): keep the session token instead.
            if (e.isPermissionError) return SignInResult.Success(accessToken) else throw e
        } ?: return SignInResult.Failed
        // A failure is ignored: a session token left on the server expires by itself.
        orNullOnFailure {
            authenticate(this, longLived)
            revokeToken(send, accessToken)
        }
        return SignInResult.Success(longLived)
    }
}

/** 2.11 sends a `translation_key`; 2.10 only the English `error`. */
private fun refusal(login: JsonObject): SignInResult {
    val key = login["translation_key"].text()
    val error = login["error"].text().orEmpty()
    return when {
        key == "rate_limited" || error.startsWith("Too many failed attempts") -> SignInResult.TooManyAttempts
        key == "user_account_disabled" || error == "User account is disabled" -> SignInResult.AccountDisabled
        else -> SignInResult.WrongPassword
    }
}

internal typealias CommandSender = suspend (command: String, args: JsonObject?) -> JsonElement?

internal suspend fun createToken(send: CommandSender, name: String): String? =
    send("auth/token/create", buildJsonObject { put("name", name) }).text()

internal suspend fun revokeToken(send: CommandSender, token: String) {
    val jti = TokenClaims.parse(token)?.tokenId ?: return
    send("auth/token/revoke", buildJsonObject { put("token_id", jti) })
}
