package io.github.hazymorning.amsel.ui.screens.pages

import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.data.library.fallbackCovers
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaUi

// Fills the same fields as the server's header, so nothing jumps when the server answers.
internal fun UiMapper.albumHeader(row: LibraryItemEntity) = AlbumUi(
    key = row.uri,
    title = row.name,
    art = rowArt(row),
    artist = row.subtitle,
    artistKey = row.artistUri,
    year = row.year,
    favorite = row.favorite,
    compilation = row.compilation || row.subtitle == null,
)

internal fun UiMapper.albumHeader(item: MediaItem) = AlbumUi(
    key = item.uri,
    title = item.name,
    art = art(item.cover),
    artist = item.artistNames.ifBlank { null },
    artistKey = item.artists.firstOrNull()?.uri,
    year = item.year,
    favorite = item.favorite == true,
    compilation = item.isCompilation || item.artistNames.isBlank(),
)

internal fun UiMapper.playlistHeader(row: LibraryItemEntity) = PlaylistUi(
    key = row.uri,
    title = row.name,
    art = rowArt(row),
    owner = row.subtitle,
    favorite = row.favorite,
    editable = row.isEditable,
    dynamic = row.isDynamic,
)

internal fun UiMapper.playlistHeader(item: MediaItem) = PlaylistUi(
    key = item.uri,
    title = item.name,
    art = art(item.cover),
    owner = item.owner?.ifBlank { null },
    favorite = item.favorite == true,
    editable = item.isEditable,
    dynamic = item.isDynamic,
)

/** Newest first, undated last, ties in the server's order; [except] leaves out the page's own album. */
internal fun UiMapper.newestFirst(albums: List<MediaItem>, except: String? = null): List<MediaUi> = albums
    .filter { it.uri != except }
    .distinctBy { it.uri }
    .sortedByDescending { it.year ?: Int.MIN_VALUE }
    .map { media(it).copy(subtitle = it.year?.toString()) }

internal fun UiMapper.pageCovers(albums: List<MediaItem>, songs: List<MediaItem>): ArtRef? =
    albumsArt(fallbackCovers(albums, songs))

// Without a picture, the covers the index holds for it, as in the Library list.
private fun UiMapper.rowArt(row: LibraryItemEntity): ArtRef? =
    artFromProxyId(row.imageProxyId) ?: albumsArt(row.albumCovers?.lines().orEmpty())

/** [items] without a picture get the index's covers, as in the Library list. */
internal suspend fun UiMapper.covered(items: List<MediaUi>, source: PageSource): List<MediaUi> {
    val covers = source.albumCovers(items.filter { it.art == null }.map { it.key })
    if (covers.isEmpty()) return items
    return items.map { item ->
        item.takeIf { it.art != null } ?: item.copy(art = albumsArt(covers[item.key].orEmpty()))
    }
}

/** The library index's albums in the order [newestFirst] gives the server's: newest first, then by name. */
internal fun UiMapper.newestFirstRows(rows: List<LibraryItemEntity>): List<MediaUi> = rows
    .sortedBy { it.sortName.lowercase() }
    .sortedByDescending { it.year ?: Int.MIN_VALUE }
    .map { media(it).copy(subtitle = it.year?.toString()) }
