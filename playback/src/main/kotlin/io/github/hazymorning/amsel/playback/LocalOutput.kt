package io.github.hazymorning.amsel.playback

interface LocalOutput {
    val id: String?

    /** Silences the output at once, ahead of the server's pause; false releases it. */
    fun hold(held: Boolean)

    /**
     * The player id once the server lists the joined phone; a client that had given up tries anew. Throws when the server
     * does not answer, and [PhoneNotReadyException] when the phone has not joined 15 s later or its client gives up.
     */
    suspend fun awaitConnected(): String
}
