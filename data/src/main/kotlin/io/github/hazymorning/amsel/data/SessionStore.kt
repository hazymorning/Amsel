package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.api.TokenClaims
import io.github.hazymorning.amsel.api.orNullOnFailure
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class StoredSession(
    val address: ServerAddress,
    val name: String?,
    val token: String,
    /** The token is sent only to the server with this id. */
    val serverId: String,
)

/** The signed-in server in the preferences, its token sealed. */
internal class SessionStore(private val prefs: PrefsStore, private val vault: TokenCipher) {
    suspend fun read(): StoredSession? {
        val p = prefs.current()
        val address = p.serverUrl?.let(ServerAddress::fromBaseUrl) ?: return null
        val token = p.sealedToken?.let { withContext(Dispatchers.IO) { vault.open(it) } } ?: return null
        return StoredSession(address, p.serverName, token, p.serverId ?: return null)
    }

    suspend fun save(session: StoredSession) =
        prefs.saveServer(session.address.toString(), session.serverId, session.name, seal(session.token))

    suspend fun saveName(name: String?) = unlessStorageFull { prefs.saveServerName(name) }

    suspend fun clear() = prefs.clearToken()

    /**
     * Long-lived tokens last 365 days and never renew: one with under 30 days left is replaced. [use] signs in with the
     * new one, false when [token] is no longer the session's.
     */
    suspend fun renew(token: String, api: MaApi, deviceName: String, use: (fresh: String) -> Boolean) {
        val claims = TokenClaims.parse(token) ?: return
        if (!claims.isLongLived || !claims.expiresWithin(RENEW_WITHIN_S, System.currentTimeMillis() / SECOND_MS)) return
        orNullOnFailure {
            val fresh = api.createToken(deviceName) ?: return
            if (!saveToken(fresh)) {
                // Not stored, so never used: revoked rather than left valid for a year.
                api.revokeToken(fresh)
            } else if (use(fresh)) {
                // If this fails, the old token expires within the 30 days it had left.
                api.revokeToken(token)
            }
        }
    }

    private suspend fun saveToken(token: String): Boolean = try {
        prefs.saveToken(seal(token))
        true
    } catch (e: IOException) {
        false
    }

    private suspend fun seal(token: String) = withContext(Dispatchers.IO) { vault.seal(token) }

    private companion object {
        const val RENEW_WITHIN_S = 30L * 24 * 3600
    }
}
