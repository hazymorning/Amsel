package io.github.hazymorning.amsel.playback

interface LocalOutput {
    val id: String?

    /** Silences the output at once, ahead of the server's pause; false releases it. */
    fun hold(held: Boolean)

    /**
     * The player id once the server lists the joined phone. Throws [PhoneNotReadyException] after 15 s, or at once when
     * the client stopped for good.
     */
    suspend fun awaitConnected(): String
}
