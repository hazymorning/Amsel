package io.github.hazymorning.amsel.data.downloads

import io.github.hazymorning.amsel.data.copyTo
import io.github.hazymorning.amsel.data.fill
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody

// A part left behind resumes with an HTTP Range.
internal class DownloadTask(private val abs: AbsClient, private val store: DownloadStore) {
    suspend fun plan(stub: DownloadManifest): DownloadManifest {
        val media = abs.item(stub.absItemId).media
        val episode = stub.absEpisodeId?.let { id ->
            media.episodes.firstOrNull { it.id == id } ?: throw AbsException(AbsException.Reason.NotFound)
        }
        val tracks = if (episode != null) listOfNotNull(episode.audioTrack) else media.tracks
        if (tracks.isEmpty()) throw AbsException(AbsException.Reason.NotFound)
        val files = tracks.mapIndexed { i, track ->
            // The server's extension becomes part of a path on the phone: letters and digits only.
            val ext = track.metadata?.ext?.trimStart('.')?.takeIf { it.matches(EXT) } ?: "audio"
            DownloadFile(
                track.ino,
                "%03d.%s".format(i + 1, ext),
                track.metadata?.size ?: 0,
                track.startOffset,
                track.duration,
            )
        }
        val chapters = (episode?.chapters ?: media.chapters).map { DownloadChapter(it.title, it.start, it.end) }
        return stub.copy(
            title = episode?.title ?: media.metadata.title ?: stub.title,
            author = stub.author ?: media.metadata.authorName ?: media.metadata.author,
            durationSec = files.sumOf { it.durationSec }.takeIf { it > 0 } ?: media.duration,
            files = files,
            chapters = chapters,
        )
    }

    suspend fun cover(manifest: DownloadManifest) = withContext(Dispatchers.IO) {
        val target = store.cover(manifest.uri)
        if (target.isFile) return@withContext
        try {
            abs.cover(manifest.absItemId).use { response ->
                if (response.isSuccessful) target.fill { part -> response.body.writeTo(part, append = false) }
            }
        } catch (e: IOException) {
            // A book without its cover still plays; the next download of it tries again.
        }
    }

    suspend fun fetch(manifest: DownloadManifest, file: DownloadFile, onProgress: (Long) -> Unit) =
        withContext(Dispatchers.IO) {
            val target = store.file(manifest.uri, file)
            if (target.isFile && (file.size == 0L || target.length() == file.size)) {
                onProgress(target.length())
                return@withContext
            }
            target.fill { part -> fetch(manifest.absItemId, file, part, onProgress) }
        }

    private suspend fun fetch(itemId: String, file: DownloadFile, part: File, onProgress: (Long) -> Unit) {
        if (file.size > 0 && part.length() > file.size) part.delete()
        val from = part.length()
        abs.file(itemId, file.ino, from).use { response ->
            when (response.code) {
                HTTP_PARTIAL -> response.body.writeTo(part, append = true) { onProgress(from + it) }

                // The server sent the whole file: the part starts again.
                HTTP_OK -> response.body.writeTo(part, append = false, onProgress)

                // All there where the last attempt ended just before the rename; else the server's file has changed.
                HTTP_RANGE_NOT_SATISFIABLE -> if (from != file.size) {
                    part.delete()
                    throw IOException("${file.name} starts again")
                }

                // AbsClient.authorized has renewed the token on a 401: this file is refused, not the account.
                401, 403 -> throw AbsException(AbsException.Reason.Refused)

                404 -> throw AbsException(AbsException.Reason.NotFound)

                else -> throw AbsException(AbsException.Reason.Server)
            }
        }
        if (file.size > 0 && part.length() != file.size) throw IOException("${file.name} came short")
    }

    private suspend fun ResponseBody.writeTo(part: File, append: Boolean, onWritten: (Long) -> Unit = {}) =
        FileOutputStream(part, append).use { byteStream().copyTo(it, onWritten) }

    private companion object {
        val EXT = Regex("[A-Za-z0-9]{1,10}")
        const val HTTP_OK = 200
        const val HTTP_PARTIAL = 206
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
    }
}
