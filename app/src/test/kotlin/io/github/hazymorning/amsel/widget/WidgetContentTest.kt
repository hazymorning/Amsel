package io.github.hazymorning.amsel.widget

import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.data.SessionState
import io.github.hazymorning.amsel.sample.PlayerSample
import io.github.hazymorning.amsel.sample.SampleData
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetContentTest {
    private val ready = SessionState.Ready(ServerInfo("s1", "2.11.0", 99), user = null)
    private val kitchen = SampleData.speakers[1]

    private fun widgetContent(speaker: SpeakerUi, name: String, nowPlaying: NowPlayingUi?, session: SessionState) =
        widgetContent(speaker, name, nowPlaying, session, canWrite = false, current = session is SessionState.Ready)

    @Test fun showsWhatPlaysWhereWhileConnected() {
        val content = widgetContent(kitchen, "Kitchen", SampleData.nowPlaying, ready)
        assertEquals("Kitchen", content.speaker)
        assertEquals("Lanterns", content.title)
        assertEquals("Marlene Vogt", content.subtitle)
        assertTrue(content.playing)
        assertEquals(40, content.volume)
        assertEquals(SampleData.nowPlaying.art?.sized(COVER_PX), content.art)
    }

    private val waiting = SessionState.Waiting("Home")

    @Test fun restsAsLastHeardOnceTheServerIsOutOfReach() {
        val content =
            widgetContent(kitchen, "Kitchen", SampleData.nowPlaying, waiting, canWrite = false, current = false)
        assertFalse(content.playing)
        assertNull(content.clockMs)
        assertEquals("Lanterns", content.title)
        assertTrue(content.signedIn)
    }

    @Test fun playsOnWhileWhatTheServerSaidHolds() {
        val content =
            widgetContent(kitchen, "Kitchen", SampleData.nowPlaying, waiting, canWrite = false, current = true)
        assertTrue(content.playing)
    }

    @Test fun signedOutSaysSo() {
        assertFalse(widgetContent(kitchen, "Kitchen", null, SessionState.NeedsSetup).signedIn)
        assertFalse(widgetContent(kitchen, "Kitchen", null, SessionState.Unsupported).signedIn)
        assertTrue(widgetContent(kitchen, "Kitchen", null, SessionState.Restoring).signedIn)
    }

    @Test fun aGroupIsNamedAsTheDockNamesIt() {
        val group = kitchen.copy(others = 2)
        assertEquals("Kitchen +2", widgetContent(group, "Kitchen", null, ready).speaker)
    }

    @Test fun thisPhoneHasNoLevelOfItsOwn() {
        val phone = SpeakerUi("phone", "", isPhone = true, volume = 30)
        val content = widgetContent(phone, "This phone", SampleData.nowPlaying.copy(speaker = phone), ready)
        assertNull(content.volume)
        assertTrue(content.phone)
    }

    @Test fun aBookIsSpoken() {
        val content = widgetContent(kitchen, "Kitchen", PlayerSample.book, ready)
        assertTrue(content.spoken)
        assertEquals("Herman Melville", content.subtitle)
    }

    @Test fun nothingPlayingShowsNoTitle() {
        val content = widgetContent(kitchen, "Kitchen", null, ready)
        assertNull(content.title)
        assertNull(content.art)
        assertFalse(content.playing)
    }

    @Test fun aPlayStartingWithoutItsTitleShowsNone() {
        val starting = SampleData.nowPlaying.copy(title = "", artist = "", album = null)
        val content = widgetContent(kitchen, "Kitchen", starting, ready)
        assertNull(content.title)
        assertNull(content.subtitle)
    }

    @Test fun withoutAnArtistTheAlbumStandsUnder() {
        val content = widgetContent(kitchen, "Kitchen", SampleData.nowPlaying.copy(artist = ""), ready)
        assertEquals("Blue Hour", content.subtitle)
    }
}
