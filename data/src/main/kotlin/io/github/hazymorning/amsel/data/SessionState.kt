package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MaUser
import io.github.hazymorning.amsel.api.ServerInfo

sealed interface SessionState {
    data object Restoring : SessionState

    data object NeedsSetup : SessionState

    /** Signed in; the socket is closed while unused, or still connecting. */
    data class Waiting(val serverName: String?) : SessionState

    data class Ready(val server: ServerInfo, val user: MaUser?) : SessionState

    data class Offline(val serverName: String?) : SessionState

    data object Unsupported : SessionState
}
