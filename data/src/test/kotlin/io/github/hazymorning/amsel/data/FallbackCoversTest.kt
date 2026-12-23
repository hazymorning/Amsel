package io.github.hazymorning.amsel.data

import androidx.room.Room
import io.github.hazymorning.amsel.data.library.LibraryDb
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FallbackCoversTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), LibraryDb::class.java)
        .allowMainThreadQueries()
        .build()
    private val dao = db.dao()

    @After fun close() = db.close()

    @Test fun `four covers, newest first, compilations last, each once`() = runTest {
        dao.upsert(
            listOf(
                artist("a"),
                album("1", "a", "c1", year = 2001),
                album("2", "a", "c2", year = 2020),
                album("3", "a", "c3", year = 2010, compilation = true),
                album("4", "a", "c2", year = 2019),
                album("5", "a", "c5", year = null),
                album("6", "a", "c6", year = 2015),
                album("7", "a", null, year = 2024),
            ),
        )
        dao.coverArtists(only = null)
        assertEquals(listOf("c2", "c6", "c1", "c5"), dao.get("library://artist/a")?.albumCovers)
    }

    @Test fun `an artist with a picture or without albums keeps none`() = runTest {
        dao.upsert(listOf(artist("a", picture = "own"), artist("b"), album("1", "a", "c1", year = 2000)))
        dao.coverArtists(only = null)
        assertNull(dao.get("library://artist/a")?.albumCovers)
        assertNull(dao.get("library://artist/b")?.albumCovers)
    }

    @Test fun `covers follow the albums when they change, in the same transaction`() = runTest {
        dao.upsert(listOf(artist("a"), album("1", "a", "c1", year = 2000)))
        dao.coverArtists(only = null)
        dao.replaceType("album", listOf(album("2", "a", "c2", year = 2001)))
        assertEquals(listOf("c2"), dao.get("library://artist/a")?.albumCovers)
        dao.replaceType("artist", listOf(artist("a")))
        assertEquals(listOf("c2"), dao.get("library://artist/a")?.albumCovers)
    }

    @Test fun `an artist second on two albums and first on none wears both covers`() = runTest {
        dao.upsert(
            listOf(
                artist("b"),
                album("1", "a", "c1", year = 2001, with = listOf("b")),
                album("2", "c", "c2", year = 2020, with = listOf("d", "b")),
            ),
        )
        dao.coverArtists(only = null)
        assertEquals(listOf("c2", "c1"), dao.get("library://artist/b")?.albumCovers)
    }

    @Test fun `its own albums lead, then those it shares, each newest first and compilations last`() = runTest {
        dao.upsert(
            listOf(
                artist("a"),
                album("1", "a", "c1", year = 2001),
                album("2", "b", "c2", year = 2024, with = listOf("a")),
                album("3", "b", "c1", year = 2023, with = listOf("a")),
                album("4", "a", "c4", year = 2010, compilation = true),
                album("5", "b", "c5", year = 2019, with = listOf("a")),
            ),
        )
        dao.coverArtists(only = null)
        assertEquals(listOf("c1", "c4", "c2", "c5"), dao.get("library://artist/a")?.albumCovers)
    }

    @Test fun `an artist whose own albums fill the four takes none it shares`() = runTest {
        dao.upsert(
            listOf(artist("a"), album("9", "b", "shared", year = 2030, with = listOf("a"))) +
                (1..4).map { album("$it", "a", "c$it", year = 2000 + it) },
        )
        dao.coverArtists(only = null)
        assertEquals(listOf("c4", "c3", "c2", "c1"), dao.get("library://artist/a")?.albumCovers)
    }

    @Test fun `the covers of many artists are looked up at once, for those that wear any`() = runTest {
        dao.upsert(listOf(artist("a"), artist("b", picture = "own"), artist("c"), album("1", "a", "c1", year = 2000)))
        dao.coverArtists(only = null)
        val unknown = (1..1200).map { "library://artist/x$it" }
        val asked = unknown + listOf("library://artist/b", "library://artist/c", "library://artist/a")
        assertEquals(mapOf("library://artist/a" to listOf("c1")), dao.coversOf(asked))
        assertEquals(emptyMap<String, List<String>>(), dao.coversOf(emptyList()))
    }

    @Test fun `an album without a picture wears its artist's, and follows it`() = runTest {
        dao.upsert(
            listOf(artist("a", picture = "pa"), album("1", "a", null, year = 2001), album("2", "a", "c2", year = 2000)),
        )
        dao.coverArtistsAndAlbums()
        assertEquals(listOf("pa"), dao.get("library://album/1")?.albumCovers)
        assertNull(dao.get("library://album/2")?.albumCovers)
        dao.replaceType("artist", listOf(artist("a", picture = "pb")))
        assertEquals(listOf("pb"), dao.get("library://album/1")?.albumCovers)
        dao.replaceType("artist", listOf(artist("a")))
        assertNull(dao.get("library://album/1")?.albumCovers)
        assertEquals(listOf("c2"), dao.get("library://artist/a")?.albumCovers)
    }

    @Test fun `an album whose artist has no row or no picture wears nothing`() = runTest {
        dao.upsert(listOf(artist("a"), album("1", "a", null, year = 2001), album("2", "gone", null, year = 2002)))
        dao.coverArtistsAndAlbums()
        assertNull(dao.get("library://album/1")?.albumCovers)
        assertNull(dao.get("library://album/2")?.albumCovers)
    }

    private fun artist(id: String, picture: String? = null) = entity("library://artist/$id", "artist", picture)

    private fun album(
        id: String,
        artist: String,
        cover: String?,
        year: Int?,
        compilation: Boolean = false,
        with: List<String> = emptyList(),
    ) = entity("library://album/$id", "album", cover).copy(
        artistUri = "library://artist/$artist",
        albumArtists = with.map { "library://artist/$it" }.ifEmpty { null },
        year = year,
        compilation = compilation,
        addedRank = id.toInt(),
    )

    private fun entity(uri: String, type: String, cover: String?) = LibraryItemEntity(
        uri = uri,
        mediaType = type,
        name = uri,
        sortName = uri,
        subtitle = null,
        imageProxyId = cover,
        year = null,
        favorite = false,
        addedRank = 0,
        playedRank = null,
        isEditable = false,
        artistUri = null,
    )
}
