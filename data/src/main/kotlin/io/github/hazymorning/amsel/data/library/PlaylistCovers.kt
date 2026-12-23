package io.github.hazymorning.amsel.data.library

import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.api.playlistTracks
import io.github.hazymorning.amsel.data.unlessStorageFull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * The server makes no cover for a dynamic smart playlist: the index's playlists without a picture get their first
 * songs' album covers. True when any got one.
 */
internal suspend fun coverPlaylists(dao: LibraryDao, api: MaApi): Boolean {
    val found = mapAFewAtATime(dao.playlistsWithoutCovers()) { uri ->
        val covers = ItemUri.parse(uri)?.let { playlistCovers(api, it) }.orEmpty()
        if (covers.isNotEmpty()) unlessStorageFull { dao.setAlbumCovers(uri, covers) }
        covers.isNotEmpty()
    }
    return found.any { it }
}

/** A long list would otherwise ask the server for hundreds of covers at once. */
internal suspend fun <T, R> mapAFewAtATime(items: List<T>, load: suspend (T) -> R): List<R> = coroutineScope {
    val calls = Semaphore(COVER_CALLS)
    items.map { async { calls.withPermit { load(it) } } }.awaitAll()
}

internal suspend fun playlistCovers(api: MaApi, playlist: ItemUri): List<String> = orNullOnFailure {
    fallbackCovers(emptyList(), api.playlistTracks(playlist.itemId, playlist.provider, 0, SONGS).items)
}.orEmpty()

private const val COVER_CALLS = 4

// The playlist page's first rows, so its header shows the same covers.
private const val SONGS = 50
