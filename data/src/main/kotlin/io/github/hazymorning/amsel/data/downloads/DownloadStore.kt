package io.github.hazymorning.amsel.data.downloads

import io.github.hazymorning.amsel.data.fileNameFor
import io.github.hazymorning.amsel.data.readJson
import io.github.hazymorning.amsel.data.writeJson
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable

/** [uri] is Music Assistant's (`library://audiobook/3`); [files] are in playing order on one timeline. */
@Serializable
data class DownloadManifest(
    val uri: String,
    val absItemId: String,
    val absEpisodeId: String? = null,
    val title: String,
    val author: String? = null,
    /** "audiobook" or "podcast_episode". */
    val mediaType: String,
    val durationSec: Double = 0.0,
    val files: List<DownloadFile> = emptyList(),
    val chapters: List<DownloadChapter> = emptyList(),
    val complete: Boolean = false,
    val addedAt: Long = 0,
) {
    val bytes: Long get() = files.sumOf { it.size }
}

@Serializable
data class DownloadFile(
    val ino: String,
    val name: String,
    val size: Long,
    val startSec: Double,
    val durationSec: Double,
)

@Serializable
data class DownloadChapter(val title: String, val startSec: Double, val endSec: Double)

/** [updatedAt] in epoch ms. */
@Serializable
data class LocalProgress(val seconds: Double, val updatedAt: Long, val finished: Boolean = false)

// [root] is kept out of backups: a book is hundreds of megabytes.
class DownloadStore(private val root: File) {
    fun dir(uri: String): File = root.resolve(fileNameFor(uri, NAME_BYTES))

    fun all(): List<DownloadManifest> =
        root.listFiles().orEmpty().mapNotNull { it.resolve(MANIFEST).readJson(DownloadManifest.serializer()) }

    fun save(manifest: DownloadManifest) =
        dir(manifest.uri).resolve(MANIFEST).writeJson(DownloadManifest.serializer(), manifest)

    fun progress(uri: String): LocalProgress? = dir(uri).resolve(PROGRESS).readJson(LocalProgress.serializer())

    fun saveProgress(uri: String, progress: LocalProgress) {
        if (dir(uri).isDirectory) dir(uri).resolve(PROGRESS).writeJson(LocalProgress.serializer(), progress)
    }

    /** A manifest from before names were checked may name a file outside the item's folder. */
    fun file(uri: String, file: DownloadFile): File {
        if (!file.name.matches(FILE_NAME)) throw IOException("Not a download's file name: ${file.name}")
        return dir(uri).resolve(file.name)
    }

    fun cover(uri: String): File = dir(uri).resolve("cover")

    @Synchronized
    fun remove(uri: String) {
        dir(uri).deleteRecursively()
    }

    fun used(uri: String): Long = dir(uri).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    private companion object {
        const val MANIFEST = "manifest.json"
        const val PROGRESS = "progress.json"
        const val NAME_BYTES = 8
        val FILE_NAME = Regex("""\p{Nd}{3,}\.[A-Za-z0-9]{1,10}""")
    }
}
