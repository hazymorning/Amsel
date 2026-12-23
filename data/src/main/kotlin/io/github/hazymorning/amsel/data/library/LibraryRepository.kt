package io.github.hazymorning.amsel.data.library

import android.database.sqlite.SQLiteFullException
import io.github.hazymorning.amsel.api.FavoriteUpdate
import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MaEvent
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.PlayProgress
import io.github.hazymorning.amsel.api.ServerInfo
import io.github.hazymorning.amsel.api.allLibraryItems
import io.github.hazymorning.amsel.api.failureOf
import io.github.hazymorning.amsel.api.inProgress
import io.github.hazymorning.amsel.api.libraryCount
import io.github.hazymorning.amsel.api.libraryItems
import io.github.hazymorning.amsel.api.orNullOnFailure
import io.github.hazymorning.amsel.data.SECOND_MS
import io.github.hazymorning.amsel.data.StorageFullException
import io.github.hazymorning.amsel.data.unlessStorageFull
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

val INDEXED_TYPES = listOf(
    MediaType.Playlist,
    MediaType.Album,
    MediaType.Artist,
    MediaType.Audiobook,
    MediaType.Podcast,
    MediaType.Radio,
)

// Kinds sync side by side, so a large album library does not hold up the artists.
class LibraryRepository(
    private val dao: LibraryDao,
    private val api: MaApi,
    // Progress events arrive for every user.
    private val userId: () -> String?,
) : LibraryQueries by dao {
    private val locks = INDEXED_TYPES.associateWith { Mutex() }
    private val running = MutableStateFlow(emptySet<MediaType>())

    // Events heard while a kind's listing loads; the listing can be older, so they are applied again over it.
    private val heard = HashMap<MediaType, MutableList<MaEvent>>()
    private val _failures = MutableStateFlow<Map<MediaType, MaException>>(emptyMap())

    val failures: StateFlow<Map<MediaType, MaException>> = _failures.asStateFlow()

    private val _replaced = MutableSharedFlow<MediaType>(extraBufferCapacity = INDEXED_TYPES.size)

    val replaced: SharedFlow<MediaType> = _replaced.asSharedFlow()
    private val _progress =
        MutableSharedFlow<ProgressUpdate>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Only the signed-in user's progress. */
    val progress: SharedFlow<ProgressUpdate> = _progress.asSharedFlow()

    val syncing: Flow<Boolean> = running.map { it.isNotEmpty() }.distinctUntilChanged()

    /** Kinds synced at least once: one of them that is empty is really empty, any other is still loading. */
    val synced: Flow<Set<MediaType>> = dao.syncedTypes().asTypes()

    val heldTypes: Flow<Set<MediaType>> = dao.mediaTypes().asTypes()

    fun observe(type: MediaType, sort: LibrarySort, limit: Int = EVERY_ROW): Flow<List<LibraryItemEntity>> =
        when (sort) {
            LibrarySort.AToZ -> dao.byName(type.api, limit)
            LibrarySort.RecentlyAdded -> dao.byAdded(type.api, limit)
            LibrarySort.RecentlyPlayed -> dao.byPlayed(type.api, limit)
        }

    suspend fun firstRows(type: MediaType, sort: LibrarySort, limit: Int) = observe(type, sort, limit).first()

    suspend fun favorites(type: MediaType, limit: Int): List<LibraryItemEntity> = dao.favorites(type.api, limit)

    suspend fun random(type: MediaType, limit: Int): List<LibraryItemEntity> = dao.random(type.api, limit)

    // The Smart Playlists plugin's are the user's; Music Assistant's built-in set shows only without them.
    suspend fun smartPlaylists(limit: Int): List<LibraryItemEntity> =
        dao.smartPlaylists(pluginOnly = true, limit).ifEmpty { dao.smartPlaylists(pluginOnly = false, limit) }

    fun observeRow(uri: String): Flow<LibraryItemEntity?> = dao.observeRow(uri).distinctUntilChanged()

    suspend fun coverPlaylists(): Boolean = coverPlaylists(dao, api)

    // Counts that differ mean items or favourites changed while no socket was open to hear it.
    suspend fun syncIfNeeded(server: ServerInfo) = syncTypes(server) { type ->
        val state = dao.syncState(type.api)
        state == null || state.serverId != server.serverId || state.schema != server.schemaVersion ||
            api.libraryCount(type) != dao.count(type.api) ||
            api.libraryCount(type, favoritesOnly = true) != dao.favoriteCount(type.api)
    }

    suspend fun syncAll(server: ServerInfo) = syncTypes(server) { true }

    private suspend fun syncTypes(server: ServerInfo, needed: suspend (MediaType) -> Boolean) {
        val failures = supervisorScope {
            INDEXED_TYPES.map { type -> async { if (needed(type)) syncType(type, server) } }
                .mapNotNull { sync -> failureOf { sync.await() } }
        }
        failures.firstOrNull()?.let { throw it }
    }

    suspend fun syncType(type: MediaType, server: ServerInfo): Unit = locks.getValue(type).withLock {
        running.update { it + type }
        synchronized(heard) { heard[type] = mutableListOf() }
        try {
            // Asked with the listing, not after it: without the ranks, Recently played would sort A to Z until
            // the counts change.
            val (added, played) = coroutineScope {
                val played = async { recentlyPlayed(type) }
                api.allLibraryItems(type, LibrarySort.RecentlyAdded) to played.await()
            }
            val playedRank = played.withIndex().associate { (i, item) -> item.uri to i }
            // A playlist's covers come from its songs, not from the listing: kept, so they are not asked again.
            val held = if (type == MediaType.Playlist) dao.coversOf(added.map { it.uri }) else emptyMap()
            dao.replaceType(
                type.api,
                added.mapIndexed { i, item ->
                    val row = item.toEntity(addedRank = i, playedRank = playedRank[item.uri])
                    row.copy(albumCovers = held[row.uri]?.takeIf { row.imageProxyId == null })
                },
            )
            synchronized(heard) { heard.remove(type) }.orEmpty().forEach { apply(it) }
            dao.setSyncState(SyncStateEntity(type.api, server.serverId, server.schemaVersion))
            _failures.update { it - type }
            _replaced.tryEmit(type)
        } catch (e: MaException) {
            throw failed(type, e)
        } catch (e: SQLiteFullException) {
            throw failed(type, StorageFullException(e))
        } finally {
            synchronized(heard) { heard.remove(type) }
            running.update { it - type }
        }
    }

    private fun failed(type: MediaType, reason: MaException): MaException {
        _failures.update { it + (type to reason) }
        return reason
    }

    // A book's last play moves only once it is finished, so the books in progress come first.
    private suspend fun recentlyPlayed(type: MediaType): List<MediaItem> {
        val played = api.libraryItems(type, LibrarySort.RecentlyPlayed, playedOnly = true)
        if (type != MediaType.Audiobook) return played
        val started = orNullOnFailure { api.inProgress(IN_PROGRESS_RANKED) }.orEmpty()
            .filter { it.mediaType == MediaType.Audiobook.api }
        return (started + played).distinctBy { it.uri }
    }

    /** True when the event changed the index. After `music_sync_completed` SyncController syncs all kinds. */
    suspend fun onEvent(event: MaEvent): Boolean {
        // Replayed over its own kind's listing only: over every kind's, a play would count again for each.
        val kind = event.objectId?.let(ItemUri::parse)?.mediaType
        synchronized(heard) {
            heard.forEach { (type, events) -> if (kind == null || kind == type.api) events += event }
        }
        var changed = false
        unlessStorageFull { changed = apply(event) }
        return changed
    }

    private suspend fun apply(event: MaEvent): Boolean = when (event.name) {
        "media_item_added", "media_item_updated" -> event.decode(MediaItem.serializer())?.let { put(it) } == true

        "media_item_deleted" -> event.objectId?.let { delete(it) } == true

        "favorite_updated" -> event.decode(FavoriteUpdate.serializer())
            ?.let { dao.setFavorite(it.uri, it.favorite == true) > 0 } == true

        "playlog_updated", "media_item_played" -> event.decode(PlayProgress.serializer())?.let { played(it) } == true

        else -> false
    }

    private suspend fun put(item: MediaItem): Boolean {
        if (!item.isLibraryItem || item.mediaType !in TYPE_NAMES) return false
        val existing = dao.get(item.uri)
        // The index holds album artists only; the server also announces every track's artist and every author.
        if (existing == null && item.mediaType == MediaType.Artist.api) return false
        val addedRank = existing?.addedRank ?: ((dao.minAddedRank(item.mediaType) ?: 0) - 1)
        val row = item.toEntityOver(existing, addedRank)
        // A metadata refresh often changes nothing in the row; a rewrite would re-run every query that observes the
        // index.
        if (row == existing) return false
        dao.upsert(listOf(row))
        if (item.mediaType == MediaType.Album.api || existing?.imageProxyId != row.imageProxyId) cover(existing, row)
        return true
    }

    private suspend fun delete(uri: String): Boolean {
        val row = dao.get(uri) ?: return false
        dao.delete(uri)
        cover(row)
        return true
    }

    private suspend fun cover(vararg changed: LibraryItemEntity?) {
        val artists = changed.flatMap { it?.coveredArtists.orEmpty() }.toSet()
        if (artists.isNotEmpty()) dao.coverArtistsAndAlbums(artists)
    }

    private suspend fun played(progress: PlayProgress): Boolean {
        val mine = progress.userId == null || progress.userId == userId()
        if (!mine || !MediaType.isSpokenWord(progress.mediaType)) return false
        val update = ProgressUpdate(
            progress.uri,
            progress.fullyPlayed == true,
            (progress.secondsPlayed ?: 0) * SECOND_MS,
        )
        _progress.tryEmit(update)
        return dao.setProgress(update.uri, update.positionMs, update.fullyPlayed) > 0
    }

    /** Optimistic favourite flip; the server's event confirms or corrects it. */
    suspend fun setFavoriteLocally(uri: String, favorite: Boolean) =
        unlessStorageFull { dao.setFavorite(uri, favorite) }

    /** For a book from a direct request, whose progress is the calling user's, unlike an item event's. */
    suspend fun rememberProgress(item: MediaItem) {
        if (item.mediaType != MediaType.Audiobook.api || !item.isLibraryItem) return
        unlessStorageFull { dao.setProgress(item.uri, item.resumePositionMs, item.fullyPlayed) }
    }

    suspend fun holdsSpokenWord(): Boolean =
        heldTypes.first().let { MediaType.Audiobook in it || MediaType.Podcast in it }

    /**
     * Returns the undo for a refused mark, which restores [before] also where the index has no row (an episode, or a
     * book from Search).
     */
    suspend fun setPlayedLocally(uri: String, played: Boolean, before: ProgressUpdate): suspend () -> Unit {
        val row = dao.get(uri)
        _progress.tryEmit(ProgressUpdate(uri, played, positionMs = 0))
        unlessStorageFull { dao.setProgress(uri, if (played) null else 0, played) }
        return {
            _progress.tryEmit(before)
            if (row != null) unlessStorageFull { dao.setProgress(uri, row.resumeMs, row.fullyPlayed) }
        }
    }

    // Where the storage is too full to clear the rows, the next sign-in's sync replaces them.
    suspend fun clear() {
        _failures.value = emptyMap()
        unlessStorageFull {
            dao.clearSyncState()
            INDEXED_TYPES.forEach { dao.clearType(it.api) }
        }
    }

    private fun Flow<List<String>>.asTypes() =
        map { names -> INDEXED_TYPES.filter { it.api in names }.toSet() }.distinctUntilChanged()

    private companion object {
        val TYPE_NAMES = INDEXED_TYPES.map { it.api }.toSet()
        const val IN_PROGRESS_RANKED = 100
        const val EVERY_ROW = -1
    }
}

data class ProgressUpdate(val uri: String, val fullyPlayed: Boolean, val positionMs: Long)
