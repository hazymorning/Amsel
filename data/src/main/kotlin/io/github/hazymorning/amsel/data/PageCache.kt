package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.MediaItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class CachedPage(
    val item: MediaItem,
    val rows: List<MediaItem> = emptyList(),
    val shelf: List<MediaItem> = emptyList(),
)

class PageCache(private val dir: File, private val serverId: suspend () -> String?) {
    suspend fun read(uri: String): CachedPage? = withContext(Dispatchers.IO) {
        val file = file(uri) ?: return@withContext null
        file.readJson(CachedPage.serializer())?.also { file.setLastModified(System.currentTimeMillis()) }
    }

    suspend fun write(uri: String, page: CachedPage): Unit = withContext(Dispatchers.IO) {
        val file = file(uri) ?: return@withContext
        val kept = page.copy(rows = page.rows.take(ROWS), shelf = page.shelf.take(ROWS))
        unlessStorageFull { file.writeJson(CachedPage.serializer(), kept) }
        file.parentFile?.listFiles()?.takeIf { it.size > PAGES }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(PAGES)
            ?.forEach { it.delete() }
    }

    suspend fun clear() {
        withContext(Dispatchers.IO) { dir.deleteRecursively() }
    }

    private suspend fun file(uri: String): File? =
        serverId()?.let { dir.resolve(fileNameFor(it, NAME_BYTES)).resolve(fileNameFor(uri, NAME_BYTES) + ".json") }

    companion object {
        const val ROWS = 100
        const val PAGES = 200
        private const val NAME_BYTES = 12
    }
}
