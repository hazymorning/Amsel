package io.github.hazymorning.amsel.api

import kotlin.time.Duration
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

public suspend fun MaApi.libraryItems(
    type: MediaType,
    sort: LibrarySort = LibrarySort.AToZ,
    offset: Int = 0,
    limit: Int = MaApi.PAGE,
    playedOnly: Boolean = false,
): List<MediaItem> = library(type, limit, sort.field, sort.descending) {
    put("offset", offset)
    if (playedOnly) put("played_only", true)
}

public suspend fun MaApi.mostPlayed(type: MediaType, limit: Int): List<MediaItem> =
    library(type, limit, "play_count") { put("played_only", true) }

/** The caller's latest likes first; before schema 86 the last change to an item stands in for its like. */
public suspend fun MaApi.favorites(type: MediaType, limit: Int): List<MediaItem> =
    library(type, limit, if (sortsByField()) "favorite_timestamp" else "timestamp_modified") { put("favorite", true) }

public suspend fun MaApi.allLibraryItems(type: MediaType, sort: LibrarySort): List<MediaItem> =
    library(type, limit = null, sort.field, sort.descending)

/** A null [limit] asks for the whole library, page by page. */
private suspend fun MaApi.library(
    type: MediaType,
    limit: Int?,
    field: String,
    descending: Boolean = true,
    filter: JsonObjectBuilder.() -> Unit = {},
): List<MediaItem> {
    val command = "music/${type.plural}/library_items"
    val byField = sortsByField()
    val build: JsonObjectBuilder.() -> Unit = {
        albumArtistsOnly(type)
        sortBy(field, descending, byField)
        filter()
    }
    if (limit == null) return listAll(command, MediaItem.serializer(), build)
    return items(command) {
        put("limit", limit)
        build()
    }
}

public suspend fun MaApi.libraryCount(type: MediaType, favoritesOnly: Boolean = false): Int =
    client.call("music/${type.plural}/count") {
        if (favoritesOnly) put("favorite_only", true)
        albumArtistsOnly(type)
    }.number()?.toInt() ?: throw MaConnectionException("No count for ${type.plural}")

public suspend fun MaApi.itemByUri(uri: String): MediaItem? =
    client.call("music/item_by_uri") { put("uri", uri) }.decodeOrNull(MediaItem.serializer())

public suspend fun MaApi.albumTracks(itemId: String, provider: String): List<MediaItem> =
    listEvery("music/albums/album_tracks", Schema.ALBUM_TRACK_PAGING) { ids(itemId, provider) }

public suspend fun MaApi.albumTracks(itemId: String, provider: String, offset: Int, limit: Int): ItemPage<MediaItem> =
    listingPage("music/albums/album_tracks", Schema.ALBUM_TRACK_PAGING, offset, limit) { ids(itemId, provider) }

/** For a library artist, the server lists library albums only. */
public suspend fun MaApi.artistAlbums(itemId: String, provider: String): List<MediaItem> =
    listEvery("music/artists/artist_albums", Schema.LISTING_PAGING) { ids(itemId, provider) }

public suspend fun MaApi.artistAlbums(itemId: String, provider: String, offset: Int, limit: Int): ItemPage<MediaItem> =
    listingPage("music/artists/artist_albums", Schema.LISTING_PAGING, offset, limit) { ids(itemId, provider) }

/**
 * From schema [paged] a call without `limit` answers at most 500 items; before it the server ignores `offset` and
 * answers all at once.
 */
private suspend fun MaApi.listEvery(command: String, paged: Int, build: JsonObjectBuilder.() -> Unit): List<MediaItem> =
    if (schema() >= paged) listAll(command, MediaItem.serializer(), build) else items(command, build = build)

/** Before schema [paged] the server cannot page: everything from [offset] on comes as the last page. */
private suspend fun MaApi.listingPage(
    command: String,
    paged: Int,
    offset: Int,
    limit: Int,
    timeout: Duration = MaSocket.CALL_TIMEOUT,
    build: JsonObjectBuilder.() -> Unit,
): ItemPage<MediaItem> = if (schema() >= paged) {
    page(command, MediaItem.serializer(), offset, limit, timeout, build)
} else {
    items(command, timeout, build).pageFrom(offset)
}

public suspend fun MaApi.playlistTracks(
    itemId: String,
    provider: String,
    offset: Int = 0,
    limit: Int = MaApi.PAGE,
): ItemPage<MediaItem> =
    listingPage("music/playlists/playlist_tracks", Schema.LONG_LISTING_PAGING, offset, limit, STREAM_TIMEOUT) {
        ids(itemId, provider)
    }

/** The server interleaves library and provider results, so each list is re-sorted, library first. */
public suspend fun MaApi.search(query: String, limitPerType: Int = 10): SearchResults {
    if (query.isBlank()) return SearchResults()
    val raw = client.call("music/search") {
        put("search_query", query)
        put("limit", limitPerType)
        put("media_types", SEARCHED.map { it.api })
    }.decodeOrNull(SearchResults.serializer()) ?: return SearchResults()
    fun List<MediaItem>.libraryFirst() = sortedBy { if (it.isLibraryItem) 0 else 1 }
    return SearchResults(
        raw.artists.libraryFirst(),
        raw.albums.libraryFirst(),
        raw.tracks.libraryFirst(),
        raw.playlists.libraryFirst(),
        raw.radio.libraryFirst(),
        raw.audiobooks.libraryFirst(),
        raw.podcasts.libraryFirst(),
    )
}

/** The calling user's history, newest first; with [queueId] only what last played on that speaker. */
public suspend fun MaApi.recentlyPlayed(
    limit: Int,
    types: List<MediaType> = listOf(MediaType.Album, MediaType.Playlist, MediaType.Artist, MediaType.Radio),
    queueId: String? = null,
): List<MediaItem> = items("music/recently_played_items") {
    put("limit", limit)
    put("media_types", types.map { it.api })
    put("user_initiated_only", true)
    queueId?.let { put("queue_id", it) }
}

// Favourites and playlist edits need the library.write scope.

public suspend fun MaApi.setFavorite(item: ItemUri, favorite: Boolean) {
    when {
        schema() >= Schema.FAVORITES_PER_USER -> client.call("music/favorites/set_item") {
            put("item", item.toString())
            put("favorite", if (favorite) JsonPrimitive(true) else JsonNull)
        }

        favorite -> client.call("music/favorites/add_item") { put("item", item.toString()) }

        else -> {
            val libraryId = if (item.isLibraryItem) item.itemId else libraryItem(item)?.itemId ?: return
            client.call("music/favorites/remove_item") {
                put("media_type", item.mediaType)
                put("library_item_id", libraryId)
            }
        }
    }
}

private suspend fun MaApi.libraryItem(item: ItemUri): MediaItem? = client.call("music/get_library_item") {
    put("media_type", item.mediaType)
    ids(item.itemId, item.provider)
}.decodeOrNull(MediaItem.serializer())

public suspend fun MaApi.addToPlaylist(dbPlaylistId: String, uris: List<String>): Unit =
    runTask("music/playlists/add_playlist_tracks") {
        put("db_playlist_id", dbPlaylistId)
        put("uris", uris)
    }

/** [positions] are the 1-based `position` values from [playlistTracks]. */
public suspend fun MaApi.removeFromPlaylist(dbPlaylistId: String, positions: List<Int>): Unit =
    runTask("music/playlists/remove_playlist_tracks") {
        put("db_playlist_id", dbPlaylistId)
        put("positions_to_remove", JsonArray(positions.map(::JsonPrimitive)))
    }

/** Listening starts before the command is sent: `tasks_updated` can arrive before the answer that names the task. */
private suspend fun MaApi.runTask(command: String, args: JsonObjectBuilder.() -> Unit): Unit = coroutineScope {
    val updates = Channel<JsonElement>(Channel.UNLIMITED)
    val listening = launch(start = CoroutineStart.UNDISPATCHED) {
        client.events.collect { if (it.name == TASKS_UPDATED) it.data?.let(updates::trySend) }
    }
    try {
        val (answer, closed) = client.callOnConnection(command, buildJsonObject(args))
        val id = answer.decodeOrNull(BackgroundTask.serializer())?.id ?: return@coroutineScope
        // A server restart drops the task without an event, so the wait ends with this connection.
        val task = merge<BackgroundTask?>(
            updates.receiveAsFlow().mapNotNull { tasks ->
                tasks.decodeOrNull(TaskListSerializer)?.firstOrNull { it.id == id && it.finished }
            },
            flow {
                closed.await()
                emit(null)
            },
        ).first() ?: throw MaConnectionException("The connection closed before $command finished")
        if (task.failed) {
            throw MaCommandException(command, MaCommandException.ERROR_UNKNOWN, task.lastError ?: task.status)
        }
    } finally {
        listening.cancel()
    }
}

/** As Music Assistant's own Artists view lists them. */
private fun JsonObjectBuilder.albumArtistsOnly(type: MediaType) {
    if (type == MediaType.Artist) put("album_artists_only", true)
}

private suspend fun MaApi.sortsByField(): Boolean = schema() >= Schema.TYPED_SORT

private fun JsonObjectBuilder.sortBy(field: String, descending: Boolean, byField: Boolean) {
    if (byField) {
        put("sort_field", field)
        put("sort_direction", if (descending) "desc" else "asc")
    } else {
        put("order_by", if (descending) "${field}_desc" else field)
    }
}

private const val TASKS_UPDATED = "tasks_updated"

private val SEARCHED = listOf(
    MediaType.Artist,
    MediaType.Album,
    MediaType.Track,
    MediaType.Playlist,
    MediaType.Radio,
    MediaType.Audiobook,
    MediaType.Podcast,
)
