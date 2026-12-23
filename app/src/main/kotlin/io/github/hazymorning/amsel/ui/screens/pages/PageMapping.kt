package io.github.hazymorning.amsel.ui.screens.pages

import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.withoutSeed
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.data.library.ProgressUpdate
import io.github.hazymorning.amsel.data.library.fallbackCovers
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaUi
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

internal fun UiMapper.albumHeader(row: LibraryItemEntity) =
    AlbumUi(media(row), row.year, compilation = row.compilation || row.subtitle == null)

internal fun UiMapper.albumHeader(item: MediaItem) =
    AlbumUi(media(item), item.year, compilation = item.isCompilation || item.artistNames.isBlank())

internal fun UiMapper.playlistHeader(row: LibraryItemEntity) = PlaylistUi(media(row), row.isEditable)

internal fun UiMapper.playlistHeader(item: MediaItem) = PlaylistUi(media(item), item.isEditable)

internal fun UiMapper.audiobookHeader(row: LibraryItemEntity) = AudiobookUi(media(row), row.narrators)

internal fun UiMapper.audiobookHeader(item: MediaItem) = AudiobookUi(media(item), item.narratorNames.ifBlank { null })

internal fun UiMapper.episode(item: MediaItem) = EpisodeUi(media(item), item.metadata?.releaseDate?.let(::dayOf))

/** The favourite and the progress follow the index, which hears of changes made anywhere. */
internal fun UiMapper.following(row: LibraryItemEntity?, header: MediaUi): MediaUi {
    val indexed = row?.let(::media) ?: return header
    return header.copy(
        art = header.art ?: indexed.art,
        favorite = indexed.favorite,
        resumeMs = indexed.resumeMs,
        fullyPlayed = indexed.fullyPlayed,
    )
}

internal fun MediaUi.with(progress: ProgressUpdate): MediaUi =
    copy(resumeMs = progress.positionMs, fullyPlayed = progress.fullyPlayed)

/** Newest first, undated last, ties in the server's order; [except] leaves out the page's own album. */
internal fun UiMapper.newestFirst(albums: List<MediaItem>, except: String? = null): List<MediaUi> = albums
    .filter { it.uri != except }
    .distinctBy { it.uri }
    .sortedByDescending { it.year ?: Int.MIN_VALUE }
    .map { media(it).copy(subtitle = it.year?.toString()) }

/** The library index's albums in the order [newestFirst] gives the server's: newest first, then by name. */
internal fun UiMapper.newestFirstRows(rows: List<LibraryItemEntity>): List<MediaUi> = rows
    .sortedBy { it.sortName.lowercase() }
    .sortedByDescending { it.year ?: Int.MIN_VALUE }
    .map { media(it).copy(subtitle = it.year?.toString()) }

internal fun UiMapper.pageCovers(albums: List<MediaItem>, songs: List<MediaItem>): ArtRef? =
    albumsArt(fallbackCovers(albums, songs))

internal suspend fun UiMapper.covered(items: List<MediaUi>, source: PageSource): List<MediaUi> {
    val covers = source.albumCovers(items.filter { it.art == null }.map { it.key })
    if (covers.isEmpty()) return items
    return items.map { item ->
        item.takeIf { it.art != null } ?: item.copy(art = albumsArt(covers[item.key].orEmpty()))
    }
}

/** The server may return the song or artist asked for under another id ([seed]). */
internal fun List<MediaItem>.similarTo(key: String, seed: MediaItem?): List<MediaItem> =
    (seed?.let(::withoutSeed) ?: this).filterNot { it.uri == key }.distinctBy { it.uri }

/** The server sends a release date as an ISO 8601 date-time or a plain date. */
internal fun dayOf(iso: String): LocalDate? = try {
    OffsetDateTime.parse(iso).toLocalDate()
} catch (_: DateTimeParseException) {
    try {
        LocalDate.parse(iso.take(ISO_DATE_LENGTH))
    } catch (_: DateTimeParseException) {
        null
    }
}

private const val ISO_DATE_LENGTH = 10
