package io.github.hazymorning.amsel.ui.model

import io.github.hazymorning.amsel.data.SessionState

enum class ServerStatus { Connected, Connecting, Offline }

fun serverStatusOf(session: SessionState): ServerStatus = when (session) {
    is SessionState.Ready -> ServerStatus.Connected
    is SessionState.Offline -> ServerStatus.Offline
    else -> ServerStatus.Connecting
}
