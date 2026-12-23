package io.github.hazymorning.amsel.ui.screens.library

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.ui.mapping.UiMapper
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.ServerStatus

@Immutable
data class LibraryUiState(
    val kind: LibraryKind = LibraryKind.Playlists,
    val sort: LibrarySort = LibrarySort.RecentlyPlayed,
    val items: List<MediaUi> = emptyList(),
    val loading: Boolean = false,
    val pending: Boolean = false,
    val offline: Boolean = false,
    @StringRes val failure: Int? = null,
    val letters: List<LetterJump> = emptyList(),
    val refreshing: Boolean = false,
    val kinds: List<LibraryKind>? = LibraryKind.AlwaysHeld,
    val single: Boolean = false,
    val playing: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = !pending && !loading && !offline && failure == null && items.isEmpty()

    /** Downloads keep their order, newest first. */
    val sortable: Boolean get() = kind != LibraryKind.Downloads && (pending || loading || items.isNotEmpty())
}

internal data class LibrarySelection(val kind: LibraryKind, val sort: LibrarySort)

internal fun selectionOf(kind: String?, sort: String?) = LibrarySelection(
    LibraryKind.entries.firstOrNull { it.name == kind } ?: LibraryKind.Playlists,
    LibrarySort.entries.firstOrNull { it.name == sort } ?: LibrarySort.RecentlyPlayed,
)

internal data class LibraryPage(
    val selection: LibrarySelection,
    val items: List<MediaUi>?,
    val letters: List<LetterJump> = emptyList(),
)

/** Drops a playlist's owner when it is the user ([you]: lower-case names), as it would repeat on every row. */
internal fun pageOf(
    selection: LibrarySelection,
    entities: List<LibraryItemEntity>,
    mapper: UiMapper,
    you: Set<String>,
) = LibraryPage(
    selection = selection,
    items = entities.map(mapper::media).map {
        val mine = selection.kind == LibraryKind.Playlists && it.subtitle?.trim()?.lowercase() in you
        if (mine) it.copy(subtitle = null) else it
    },
    letters = if (selection.sort == LibrarySort.AToZ) letterJumps(entities.map { it.sortName }) else emptyList(),
)

/** An empty list before its kind's first finished sync ([synced]) is still loading, not empty. */
internal fun libraryState(page: LibraryPage, syncing: Boolean, status: ServerStatus, synced: Boolean): LibraryUiState {
    val empty = page.items?.isEmpty() == true
    val offline = empty && status == ServerStatus.Offline
    val firstSync = empty && !synced && !offline && (syncing || status == ServerStatus.Connecting)
    return LibraryUiState(
        kind = page.selection.kind,
        sort = page.selection.sort,
        items = page.items.orEmpty(),
        loading = page.items == null || firstSync,
        offline = offline,
        letters = page.letters,
    )
}
