package io.github.hazymorning.amsel.data.library

import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.api.playlistTracks
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Gives the index's playlists without a picture their first songs' album covers: the server makes none for a
 * dynamic smart playlist (docs/API-NOTES.md, "Images"). True when any playlist got covers.
 */
internal suspend fun coverPlaylists(dao: LibraryDao, api: MaApi): Boolean {
    val bare = dao.playlistsWithoutCovers()
    if (bare.isEmpty()) return false
    val calls = Semaphore(COVER_CALLS)
    return coroutineScope {
        bare.map { uri ->
            async {
                val playlist = ItemUri.parse(uri) ?: return@async false
                val covers = calls.withPermit { playlistCovers(api, playlist) }
                if (covers.isNotEmpty()) dao.setAlbumCovers(uri, covers.joinToString("\n"))
                covers.isNotEmpty()
            }
        }.awaitAll().any { it }
    }
}

/** [fallbackCovers] of [playlist]'s first songs; none when the server cannot list them. */
internal suspend fun playlistCovers(api: MaApi, playlist: ItemUri): List<String> = orNullOnFailure {
    fallbackCovers(emptyList(), api.playlistTracks(playlist.itemId, playlist.provider, 0, SONGS).items)
}.orEmpty()

private const val COVER_CALLS = 4

// The playlist page's first rows, so its header shows the same covers.
private const val SONGS = 50
