package io.github.hazymorning.amsel.ui.screens.home

import io.github.hazymorning.amsel.data.ServerExtras
import io.github.hazymorning.amsel.sample.HomeSample
import io.github.hazymorning.amsel.sample.SampleData
import io.github.hazymorning.amsel.ui.model.ItemAction
import io.github.hazymorning.amsel.ui.model.mediaActions
import io.github.hazymorning.amsel.ui.model.trackActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinActionsTest {
    private val pinnable =
        listOf(SampleData.albums[0], SampleData.playlists[0], SampleData.artists[0], HomeSample.stations[0])
    private val pins = setOf(ItemAction.PinToHome, ItemAction.UnpinFromHome)
    private val extras = ServerExtras(mix = true, similarSongs = true)

    @Test fun albumsPlaylistsArtistsAndStationsCanBePinnedLast() = pinnable.forEach { item ->
        assertEquals(ItemAction.PinToHome, mediaActions(item, pinned = false).actions.last())
        assertEquals(ItemAction.UnpinFromHome, mediaActions(item, pinned = true).actions.last())
        assertEquals(ItemAction.PinToHome, mediaActions(item, false, extras = extras).actions.last())
        assertEquals(1, mediaActions(item, pinned = false).actions.count { it in pins })
    }

    @Test fun withoutAHomeToPinToNeitherIsOffered() {
        assertTrue(mediaActions(SampleData.albums[0]).actions.none { it in pins })
    }

    @Test fun songsAreNotPinned() {
        assertTrue(trackActions(SampleData.tracks[0]).actions.none { it in pins })
    }
}
