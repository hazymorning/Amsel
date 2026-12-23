package io.github.hazymorning.amsel.ui

import io.github.hazymorning.amsel.app.Offer
import io.github.hazymorning.amsel.ui.components.DockActions
import io.github.hazymorning.amsel.ui.model.PlayerControl

internal open class NoShellActions : ShellActions {
    override fun playOn() = Unit

    override fun group() = Unit

    override fun volume() = Unit

    override fun sleepTimer() = Unit

    override fun toggleFavorite() = Unit

    override fun control(control: PlayerControl) = Unit

    override fun take(offer: Offer) = Unit

    override fun dismiss(offer: Offer) = Unit

    override fun opened() = Unit
}

internal val NoDockActions = DockActions(
    open = {},
    arrange = {},
    playOn = {},
    volume = {},
    sleepTimer = {},
    toggleFavorite = {},
    control = {},
)
