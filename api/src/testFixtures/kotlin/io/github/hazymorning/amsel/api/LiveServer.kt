package io.github.hazymorning.amsel.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue

/** The one scripts/test-server/live.sh starts. */
val liveServer: ServerAddress? = System.getenv("MA_URL")?.let { checkNotNull(ServerAddress.parse(it)) }

/** Skipped without a [liveServer]. What [block] starts in its scope ends with the connection. */
fun withLiveApi(block: suspend CoroutineScope.(MaApi, MaClient) -> Unit): Unit = runBlocking {
    assumeTrue("MA_URL not set", liveServer != null)
    signedIn("amsel", "amsel-test-pw", block)
}

suspend fun signedIn(user: String, password: String, block: suspend CoroutineScope.(MaApi, MaClient) -> Unit) {
    val address = checkNotNull(liveServer)
    val auth = MaAuth(OkHttpClient())
    val id = auth.probe(address).info.serverId
    val signIn = auth.signIn(address, id, user, password, "Amsel (live test)")
    assertTrue("sign in: $signIn", signIn is SignInResult.Success)
    val token = (signIn as SignInResult.Success).token
    // The tests set the server up as well, with commands Amsel does not have.
    withConnection(address, token, id, speakerAccess = {}) { client -> block(MaApi(client), client) }
}

suspend fun MaApi.queue(queueId: String): PlayerQueue? = queues().firstOrNull { it.queueId == queueId }

/** The ids by name. They appear only seconds after they connect: docs/API-NOTES.md, "Test server recipe". */
suspend fun MaApi.fakeSpeakers(): Map<String, String> = waitFor(60_000) {
    players().filter { it.isShownSpeaker(null) && it.available }.associate { it.shownName to it.playerId }
        .takeIf { it.keys.containsAll(listOf("Kitchen", "Living Room", "Bathroom")) }
}

suspend fun <T : Any> waitFor(timeoutMs: Long = 20_000, check: suspend () -> T?): T = withTimeout(timeoutMs) {
    var value = check()
    while (value == null) {
        delay(100)
        value = check()
    }
    value
}
