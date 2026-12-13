package io.github.hazymorning.amsel.data.library

import io.github.hazymorning.amsel.api.MediaItem

/**
 * For an artist or playlist without a picture that the index holds no covers for: those of [albums],
 * compilations last and newest first, then of [songs]' albums, as a song's own picture is often its file's
 * copy of the album's. Proxy ids, at most [ALBUM_COVERS].
 */
fun fallbackCovers(albums: List<MediaItem>, songs: List<MediaItem>): List<String> {
    val newestFirst = compareBy<MediaItem> { it.isCompilation }.thenByDescending { it.year ?: Int.MIN_VALUE }
    val ofAlbums = albums.sortedWith(newestFirst).mapNotNull { it.cover?.proxyId }
    val ofSongs = songs.mapNotNull { (it.album?.cover ?: it.cover)?.proxyId }
    return (ofAlbums + ofSongs).distinct().take(ALBUM_COVERS)
}
