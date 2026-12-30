package io.github.hazymorning.amsel.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PrivatePartsTest {
    private fun assertLogged(expected: String, said: String) = assertEquals(expected, said.withoutPrivateParts())

    @Test fun whereTheServerStandsIsLeftOutHoweverAnErrorNamesIt() {
        assertLogged(
            "Failed to connect to ‹host›/‹public address›:8095",
            "Failed to connect to a1b2c3.myfritz.net/84.12.3.4:8095",
        )
        assertLogged(
            "failed to connect to ‹host›/‹local address› (port 8095) from /‹local address› (port 43210) after 3000ms",
            "failed to connect to nas/192.168.178.20 (port 8095) from /10.0.0.2 (port 43210) after 3000ms",
        )
        assertLogged("Unable to resolve host \"‹host›\": No address", "Unable to resolve host \"nas\": No address")
        assertLogged("Could not reach http://‹host›:8095", "Could not reach http://nas:8095")
        assertLogged("Could not reach https://‹host›/music", "Could not reach https://music.example.org/music")
        assertLogged("Could not reach http://‹local address›:8095", "Could not reach http://192.168.178.20:8095")
        assertLogged("Could not reach http://[‹local address›]:8095", "Could not reach http://[fd00::12]:8095")
        assertLogged("Failed to connect to /[‹public address›]:443", "Failed to connect to /[2003:e5:1f00::1]:443")
        assertLogged("Hostname ‹host› not verified:", "Hostname music.example.org not verified:")
    }

    @Test fun tokensIdsAndHeadphonesAreLeftOut() {
        assertLogged("Player ‹id› is not available", "Player 0f1e2d3c4b5a69788796a5b4c3d2e1f0 is not available")
        assertLogged("AudioTrack routed to ‹device› type=8 id=3", "AudioTrack routed to Anna's Buds type=8 id=3")
    }

    @Test fun whatHappenedStays() {
        for (said in listOf(
            "Connected to Music Assistant 2.11.3, schema 99",
            "player_queues/play_media failed (10): The player is not available",
            "Attempt 0 ended: Lost(cause=java.net.SocketException: Software caused connection abort)",
            "Correction flush: leadMs=-412 queuedMs=0 head=1024 written=2048",
            "at io.github.hazymorning.amsel.app.LogStore.start(LogStore.kt:12)",
            "at okhttp3.internal.http2.Http2Stream.takeHeaders(r8-map-id-0f1e2d3c4b5a69788796a5b4c3d2e1f0:12)",
            "ApplicationExitInfo(timestamp=30.12.26, 10:15 process=io.github.hazymorning.amsel reason=6 (ANR))",
        )) {
            assertLogged(said, said)
        }
    }
}
