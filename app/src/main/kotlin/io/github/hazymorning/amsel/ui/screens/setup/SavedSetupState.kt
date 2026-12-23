package io.github.hazymorning.amsel.ui.screens.setup

import io.github.hazymorning.amsel.api.ServerAddress
import io.github.hazymorning.amsel.api.ServerInfo
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

private object ServerAddressSerializer : KSerializer<ServerAddress> {
    override val descriptor = PrimitiveSerialDescriptor("ServerAddress", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: ServerAddress) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): ServerAddress =
        ServerAddress.fromBaseUrl(decoder.decodeString()) ?: throw SerializationException("Not a server address")
}

@Serializable
internal data class SelectedServer(
    @Serializable(with = ServerAddressSerializer::class) val address: ServerAddress,
    val info: ServerInfo,
    val fromList: Boolean,
    val offersHomeAssistant: Boolean,
) {
    fun signInState() = SignInUiState(info.name.orEmpty(), hostOf(address), offersHomeAssistant)
}

/** Never holds the password. */
@Serializable
internal data class SavedSetupState(
    val step: SetupStep,
    val serverStep: ServerStep,
    val address: String,
    val notFound: Boolean,
    val chosen: SelectedServer?,
    val username: String,
)

internal fun SetupUiState.kept(chosen: SelectedServer?) =
    SavedSetupState(step, server.step, server.address, server.notFound, chosen, signIn?.username.orEmpty())

internal fun SavedSetupState.restored(): SetupUiState? {
    val server = ServerUiState(serverStep, address = address, notFound = notFound)
    val signIn = chosen?.signInState()?.copy(username = username)
    return when {
        step == SetupStep.SignIn && signIn != null -> SetupUiState(step, server, signIn)
        step == SetupStep.Server && serverStep == ServerStep.Address -> SetupUiState(step, server)
        step == SetupStep.Server -> null
        else -> SetupUiState()
    }
}
