package io.github.hazymorning.amsel.playback

import android.provider.MediaStore
import io.github.hazymorning.amsel.api.ItemPage
import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.LibrarySort
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaItemImage
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.SearchResults
import io.github.hazymorning.amsel.api.albumTracks
import io.github.hazymorning.amsel.api.artistAlbums
import io.github.hazymorning.amsel.api.libraryItems
import io.github.hazymorning.amsel.api.listening
import io.github.hazymorning.amsel.api.playlistTracks
import io.github.hazymorning.amsel.api.podcastEpisodes
import io.github.hazymorning.amsel.api.recentlyPlayed
import io.github.hazymorning.amsel.api.search
import io.github.hazymorning.amsel.api.started

/** [played] is the played fraction (0 to 1) of a book or an episode, null for music. */
data class BrowseNode(
    val uri: String,
    val title: String,
    val subtitle: String?,
    val cover: MediaItemImage?,
    val browsable: Boolean,
    val mediaType: String,
    val played: Double? = null,
    val finished: Boolean = false,
)

interface Catalog {
    suspend fun recent(limit: Int): List<BrowseNode>

    suspend fun inProgress(limit: Int): List<BrowseNode>

    suspend fun holds(tab: String): Boolean

    suspend fun library(tab: String, offset: Int, limit: Int): List<BrowseNode>

    suspend fun children(parentUri: String, offset: Int, limit: Int): List<BrowseNode>

    /** [focus] is MediaStore's `EXTRA_MEDIA_FOCUS`; null when the server finds nothing. */
    suspend fun search(query: String, focus: String?): String?
}

/** [covers] gives an item without a picture one of its covers from the index: the car loads a cover as one image. */
class DataCatalog(
    private val api: MaApi,
    private val wake: () -> Unit,
    private val indexed: suspend (MediaType) -> Boolean,
    private val covers: suspend (uris: List<String>) -> Map<String, String>,
) : Catalog {
    override suspend fun recent(limit: Int): List<BrowseNode> {
        wake()
        val kinds = listOf(MediaType.Album, MediaType.Playlist, MediaType.Artist)
        return api.recentlyPlayed(limit, kinds).map { it.node() }.withCovers()
    }

    override suspend fun inProgress(limit: Int): List<BrowseNode> {
        wake()
        // One that cannot be read again stays as listed rather than emptying the list.
        return api.started(limit).map { (listed, fresh) -> (fresh ?: listed).node() }
    }

    override suspend fun holds(tab: String): Boolean = typeOf(tab)?.let { indexed(it) } == true

    override suspend fun library(tab: String, offset: Int, limit: Int): List<BrowseNode> {
        val type = typeOf(tab) ?: return emptyList()
        wake()
        return api.libraryItems(type, LibrarySort.AToZ, offset = offset, limit = limit).map { it.node() }.withCovers()
    }

    private val listings = mapOf<String, suspend (of: ItemUri, offset: Int, limit: Int) -> ItemPage<MediaItem>>(
        MediaType.Podcast.api to { of, offset, limit -> api.podcastEpisodes(of.itemId, of.provider, offset, limit) },
        MediaType.Playlist.api to { of, offset, limit -> api.playlistTracks(of.itemId, of.provider, offset, limit) },
        MediaType.Album.api to { of, offset, limit -> api.albumTracks(of.itemId, of.provider, offset, limit) },
        MediaType.Artist.api to { of, offset, limit -> api.artistAlbums(of.itemId, of.provider, offset, limit) },
    )

    override suspend fun children(parentUri: String, offset: Int, limit: Int): List<BrowseNode> {
        val parent = ItemUri.parse(parentUri) ?: return emptyList()
        val listing = listings[parent.mediaType] ?: return emptyList()
        wake()
        // A server that cannot page a listing sends everything from the offset on.
        return listing(parent, offset, limit).items.take(limit).map { it.node() }.withCovers()
    }

    override suspend fun search(query: String, focus: String?): String? {
        wake()
        return bestMatch(query, focus, api.search(query, limitPerType = SEARCH_LIMIT))?.uri
    }

    private fun typeOf(tab: String): MediaType? = MediaType.entries.firstOrNull { it.api == tab }

    private suspend fun List<BrowseNode>.withCovers(): List<BrowseNode> {
        val bare = filter { it.cover == null }.map { it.uri }
        if (bare.isEmpty()) return this
        val held = covers(bare)
        return map { node ->
            val cover = held[node.uri]?.takeIf { node.cover == null } ?: return@map node
            node.copy(cover = MediaItemImage(proxyId = cover))
        }
    }

    private fun MediaItem.node() = BrowseNode(
        uri = uri,
        title = name,
        subtitle = subtitle,
        cover = cover,
        browsable = mediaType in listings,
        mediaType = mediaType,
        played = if (isSpokenWord) playedFraction() else null,
        finished = fullyPlayed == true,
    )

    private fun MediaItem.playedFraction(): Double =
        listening(duration, resumePositionMs, fullyPlayed == true)?.share?.toDouble() ?: 0.0
}

/** An exact name match first, then the first result of the named kind, or with none named the first song. */
internal fun bestMatch(query: String, focus: String?, results: SearchResults): MediaItem? {
    val focused = when (focus) {
        MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE -> results.artists
        MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE -> results.albums
        PLAYLIST_FOCUS -> results.playlists
        MediaStore.Audio.Media.ENTRY_CONTENT_TYPE -> results.tracks
        else -> null
    }
    val kinds = focused?.let(::listOf) ?: with(results) {
        listOf(artists, albums, playlists, tracks, audiobooks, podcasts, radio)
    }
    val named = query.trim()
    return kinds.firstNotNullOfOrNull { items -> items.firstOrNull { it.name.equals(named, ignoreCase = true) } }
        ?: (focused ?: results.tracks).firstOrNull()
        ?: kinds.firstNotNullOfOrNull { it.firstOrNull() }
}

private const val SEARCH_LIMIT = 5

private const val PLAYLIST_FOCUS = "vnd.android.cursor.item/playlist"
