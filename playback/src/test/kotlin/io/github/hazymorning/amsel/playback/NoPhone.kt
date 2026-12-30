package io.github.hazymorning.amsel.playback

import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.data.SeekTracker
import kotlinx.coroutines.CoroutineScope

internal object NoPhone : LocalOutput {
    override val id: String? = null

    override fun hold(held: Boolean) = Unit

    override suspend fun awaitConnected(): String = throw PhoneNotReadyException()
}

internal fun speakerCommands(
    api: MaApi,
    seeks: SeekTracker,
    scope: CoroutineScope,
    phone: LocalOutput = NoPhone,
    wake: () -> Unit = {},
    elapsedRealtime: () -> Long = { System.nanoTime() / 1_000_000 },
): MaSpeakerCommands {
    val seekDispatcher = SeekDispatcher(api, wake, seeks, phone, scope, elapsedRealtime, onFailed = {})
    val dispatcher = PlayDispatcher(
        api,
        phone,
        scope,
        seeks,
        seekIn = seekDispatcher::seekIn,
        starting = seekDispatcher::starting,
        phoneMixStarts = {},
        onFailed = {},
        elapsedRealtime,
    )
    return MaSpeakerCommands(api, dispatcher, wake, seeks, seekDispatcher, scope, leaveGroupOf = {})
}
