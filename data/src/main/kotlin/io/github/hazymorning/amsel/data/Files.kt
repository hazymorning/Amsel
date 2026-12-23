package io.github.hazymorning.amsel.data

import android.database.sqlite.SQLiteFullException
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.api.MaJson
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.KSerializer

fun <T> File.readJson(serializer: KSerializer<T>): T? = try {
    MaJson.decodeFromString(serializer, readText())
} catch (e: IOException) {
    null
} catch (e: IllegalArgumentException) {
    null
}

fun <T> File.writeJson(serializer: KSerializer<T>, value: T) = replaceText(MaJson.encodeToString(serializer, value))

fun File.replaceText(text: String) = fill { part ->
    try {
        part.writeText(text)
    } catch (e: IOException) {
        part.delete()
        throw e
    }
}

/** Whole or not at all: [write] fills a `.part` beside the file, which takes its place only when that succeeds. */
inline fun File.fill(write: (part: File) -> Unit) {
    parentFile?.mkdirs()
    val part = File("$path.part")
    write(part)
    if (!part.renameTo(this)) throw IOException("Could not keep $name")
}

class StorageFullException(cause: Throwable) : MaException("The storage is full", cause)

/** For what Amsel can do without: with the storage full it is not kept, and nothing is said. */
inline fun unlessStorageFull(store: () -> Unit) {
    try {
        store()
    } catch (e: IOException) {
    } catch (e: SQLiteFullException) {
    }
}

suspend fun InputStream.copyTo(out: OutputStream, onWritten: (bytes: Long) -> Unit) {
    val buffer = ByteArray(COPY_BUFFER)
    var written = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = read(buffer)
        if (read < 0) return
        out.write(buffer, 0, read)
        written += read
        onWritten(written)
    }
}

private const val COPY_BUFFER = 64 * 1024

internal fun fileNameFor(text: String, bytes: Int): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(bytes).joinToString("") { "%02x".format(it) }
