package io.github.hazymorning.amsel.ui.screens.library

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryScrollPositionsTest {
    private fun LibraryScrollPositions.at(kind: LibraryKind): Pair<Int, Int> = if (kind.covers) {
        grid(kind).let { it.firstVisibleItemIndex to it.firstVisibleItemScrollOffset }
    } else {
        list(kind).let { it.firstVisibleItemIndex to it.firstVisibleItemScrollOffset }
    }

    @Test fun fromWhereTheHeaderShowsTheNextKindOpensAtTheSameHeight() {
        val places = LibraryScrollPositions(mapOf("Albums" to listOf(0, 40), "Artists" to listOf(30, 12)))
        places.handOver(LibraryKind.Albums, LibraryKind.Artists)
        assertEquals(0 to 40, places.at(LibraryKind.Artists))
    }

    /** A kind shown again starts at its first item, not where it was left. */
    @Test fun fromFurtherDownTheNextKindOpensAtItsFirstItem() {
        val places = LibraryScrollPositions(mapOf("Albums" to listOf(12, 0), "Artists" to listOf(30, 12)))
        places.handOver(LibraryKind.Albums, LibraryKind.Artists)
        assertEquals(1 to 0, places.at(LibraryKind.Artists))
    }

    @Test fun fromFurtherDownTheNextKindOpensJustPastItsHeaderWhereItShowedIt() {
        val places = LibraryScrollPositions(mapOf("Artists" to listOf(30, 12), "Albums" to listOf(0, 0)))
        places.handOver(LibraryKind.Artists, LibraryKind.Albums)
        assertEquals(1 to 0, places.at(LibraryKind.Albums))
    }
}
