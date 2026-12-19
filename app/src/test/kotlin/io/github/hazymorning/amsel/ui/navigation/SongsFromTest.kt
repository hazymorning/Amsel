package io.github.hazymorning.amsel.ui.navigation

import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import org.junit.Assert.assertEquals
import org.junit.Test

class SongsFromTest {
    private fun song(n: Int) = MediaUi("library://track/$n", MediaKind.Track, "Song $n")

    @Test fun aSongPlaysOnThroughTheSongsAfterItAndNothingElse() {
        val album = MediaUi("library://album/1", MediaKind.Album, "Album")
        val listed = listOf(song(1), song(2), album, song(3))
        assertEquals(listOf("library://track/2", "library://track/3"), songsFrom(song(2), listed))
    }

    @Test fun aSongOutsideTheListPlaysAlone() {
        assertEquals(listOf("library://track/9"), songsFrom(song(9), listOf(song(1))))
        assertEquals(listOf("library://track/9"), songsFrom(song(9), emptyList()))
    }
}
