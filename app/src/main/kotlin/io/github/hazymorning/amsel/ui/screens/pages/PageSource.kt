package io.github.hazymorning.amsel.ui.screens.pages

import io.github.hazymorning.amsel.AppGraph
import io.github.hazymorning.amsel.api.ConnectionState
import io.github.hazymorning.amsel.api.ItemPage
import io.github.hazymorning.amsel.api.ItemUri
import io.github.hazymorning.amsel.api.MaApi
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.albumTracks
import io.github.hazymorning.amsel.api.artistAlbums
import io.github.hazymorning.amsel.api.artistTopTracks
import io.github.hazymorning.amsel.api.itemByUri
import io.github.hazymorning.amsel.api.playlistTracks
import io.github.hazymorning.amsel.api.podcastEpisodes
import io.github.hazymorning.amsel.api.similarArtists
import io.github.hazymorning.amsel.api.similarTracks
import io.github.hazymorning.amsel.data.CachedPage
import io.github.hazymorning.amsel.data.PageCache
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.data.library.LibraryRepository
import io.github.hazymorning.amsel.data.library.ProgressUpdate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

interface PageSource {
    fun row(key: String): Flow<LibraryItemEntity?>

    suspend fun cachedAlbums(key: String): List<LibraryItemEntity>

    suspend fun item(key: String): MediaItem?

    suspend fun albumTracks(key: String): List<MediaItem>

    suspend fun artistAlbums(key: String): List<MediaItem>

    suspend fun artistTopTracks(key: String): List<MediaItem>

    suspend fun playlistTracks(key: String, offset: Int, limit: Int): ItemPage<MediaItem>

    suspend fun episodes(key: String, offset: Int, limit: Int): ItemPage<MediaItem>

    /** Empty for local files. */
    suspend fun similarArtists(key: String): List<MediaItem>

    /** Fails with a command error where no music service knows the song. */
    suspend fun similarSongs(key: String): List<MediaItem>

    val progress: Flow<ProgressUpdate>

    suspend fun shown(key: String): CachedPage?

    suspend fun keep(key: String, page: CachedPage)

    suspend fun albumCovers(keys: List<String>): Map<String, List<String>>

    suspend fun connectedAgain()
}

class ServerPageSource(
    private val api: MaApi,
    private val library: () -> LibraryRepository,
    private val cache: PageCache,
    private val connected: Flow<Boolean>,
) : PageSource {
    override fun row(key: String): Flow<LibraryItemEntity?> = flow { emitAll(library().observeRow(key)) }

    override suspend fun cachedAlbums(key: String): List<LibraryItemEntity> = library().albumsBy(key)

    override suspend fun item(key: String): MediaItem? = api.itemByUri(key)?.also {
        if (it.mediaType == MediaType.Audiobook.api) library().rememberProgress(it)
    }

    override suspend fun albumTracks(key: String): List<MediaItem> = of(key, api::albumTracks)

    override suspend fun artistAlbums(key: String): List<MediaItem> = of(key, api::artistAlbums)

    override suspend fun artistTopTracks(key: String): List<MediaItem> = of(key, api::artistTopTracks)

    override suspend fun playlistTracks(key: String, offset: Int, limit: Int): ItemPage<MediaItem> =
        of(key) { id, provider -> api.playlistTracks(id, provider, offset, limit) }

    override suspend fun episodes(key: String, offset: Int, limit: Int): ItemPage<MediaItem> =
        of(key) { id, provider -> api.podcastEpisodes(id, provider, offset, limit) }

    override suspend fun similarArtists(key: String): List<MediaItem> = of(key, api::similarArtists)

    override suspend fun similarSongs(key: String): List<MediaItem> = of(key, api::similarTracks)

    override val progress: Flow<ProgressUpdate> = flow { emitAll(library().progress) }

    override suspend fun shown(key: String): CachedPage? = cache.read(key)

    override suspend fun keep(key: String, page: CachedPage) = cache.write(key, page)

    override suspend fun albumCovers(keys: List<String>): Map<String, List<String>> = library().coversOf(keys)

    override suspend fun connectedAgain() {
        connected.dropWhile { it }.first { it }
    }

    private suspend fun <T> of(key: String, load: suspend (id: String, provider: String) -> T): T {
        val uri = requireNotNull(ItemUri.parse(key)) { "Not an item uri: $key" }
        return load(uri.itemId, uri.provider)
    }
}

internal fun AppGraph.pageSource(): PageSource = ServerPageSource(
    data.session.api,
    { data.library },
    data.pages,
    data.session.client.state.map { it is ConnectionState.Connected },
)
