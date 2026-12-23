package io.github.hazymorning.amsel.api

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.serialization.json.put

public const val POPULAR_TRACKS: Int = 5

private const val TOP_TRACKS = "music/artists/top_tracks"
private val TOP_TRACKS_TIMEOUT = 10.seconds

/**
 * `top_tracks` is slow, and empty for local files. From schema 92 the artist's first tracks are asked alongside; before
 * it only when needed, as the server then answers every track.
 */
public suspend fun MaApi.artistTopTracks(itemId: String, provider: String): List<MediaItem> {
    val paged = schema() >= Schema.LISTING_PAGING
    val own = suspend { artistTracks(itemId, provider) }
    val top = suspend {
        orNullOnFailure { firstTracks(TOP_TRACKS, itemId, provider, paged, TOP_TRACKS_TIMEOUT) }.orEmpty()
    }
    if (!paged) return top().ifEmpty { own() }
    // A failing fallback must not cancel the ranking; it is needed only when the ranking is empty.
    return supervisorScope {
        val stand = async { own() }
        val ranked = top()
        if (ranked.isNotEmpty()) ranked.also { stand.cancel() } else stand.await()
    }
}

public suspend fun MaApi.artistTracks(itemId: String, provider: String): List<MediaItem> =
    firstTracks("music/artists/artist_tracks", itemId, provider, schema() >= Schema.LISTING_PAGING)

/** Before schema 92 ([paged] false) these listings take no limit and answer every track, so the list is cut here. */
private suspend fun MaApi.firstTracks(
    command: String,
    itemId: String,
    provider: String,
    paged: Boolean,
    timeout: Duration = MaSocket.CALL_TIMEOUT,
): List<MediaItem> = items(command, timeout) {
    ids(itemId, provider)
    if (paged) put("limit", POPULAR_TRACKS)
}.take(POPULAR_TRACKS)
