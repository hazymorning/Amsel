package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.data.ItemPosition
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ListeningPlaceTest {
    private val book = NowPlayingUi(
        title = "The Long Road",
        artist = "",
        speaker = SpeakerUi(id = "kitchen", name = "Kitchen"),
        key = "library://audiobook/2",
        kind = MediaKind.Audiobook,
        durationMs = 3_600_000,
        positionMs = 600_000,
        isPlaying = true,
    )

    @Test fun `a book that plays reports where it is until it stops`() = runTest {
        val shown = MutableStateFlow<NowPlayingUi?>(book)
        val places = mutableListOf<ItemPosition?>()
        backgroundScope.launch { shown.listeningPlaces({ currentTime }, { true }, 10_000).collect { places += it } }
        runCurrent()
        advanceTimeBy(10_001)
        assertEquals(listOf(600_000L, 610_000L), places.map { it?.positionMs })
        shown.value = book.copy(isPlaying = false, positionMs = 611_000, positionAtMs = currentTime)
        runCurrent()
        assertEquals(null, places.last())
    }

    @Test fun `songs and a book on its way are not places`() = runTest {
        val shown = MutableStateFlow<NowPlayingUi?>(book.copy(kind = MediaKind.Track))
        val places = mutableListOf<ItemPosition?>()
        backgroundScope.launch { shown.listeningPlaces({ currentTime }, { true }).collect { places += it } }
        runCurrent()
        shown.value = book.copy(arriving = true)
        runCurrent()
        assertEquals(listOf<ItemPosition?>(null), places)
    }

    @Test fun `another user's book is no place of this one's until the server names them`() = runTest {
        val shown = MutableStateFlow<NowPlayingUi?>(book)
        var yours = false
        val places = mutableListOf<ItemPosition?>()
        backgroundScope.launch { shown.listeningPlaces({ currentTime }, { yours }, 10_000).collect { places += it } }
        runCurrent()
        yours = true
        advanceTimeBy(10_001)
        assertEquals(listOf(null, ItemPosition(book.key!!, 610.0)), places)
    }
}
