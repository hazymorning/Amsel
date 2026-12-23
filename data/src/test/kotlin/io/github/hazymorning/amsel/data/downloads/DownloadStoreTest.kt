package io.github.hazymorning.amsel.data.downloads

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadStoreTest {
    private val abs = FakeAbs()
    private val client = AbsClient(OkHttpClient(), MemoryAbsAccounts(), reachesHome = { true })
    private val root: File = Files.createTempDirectory("downloads").toFile()
    private val store = DownloadStore(root)

    @After fun close() {
        abs.close()
        root.deleteRecursively()
    }

    @Test fun `a manifest naming a file outside its folder fetches and writes nothing`() = runBlocking {
        val file = DownloadFile("1", "001.mp3/../../x", 300_000, 0.0, 100.0)
        val stale = DownloadManifest(
            BOOK,
            "book1",
            title = "Das dicke Buch",
            mediaType = "audiobook",
            files = listOf(file),
        )
        store.save(stale)
        assertThrows(IOException::class.java) { store.file(BOOK, file) }
        val fetched = runCatching { DownloadTask(client, store).fetch(stale, file) {} }
        assertTrue(fetched.exceptionOrNull() is IOException)
        assertEquals(listOf("manifest.json"), root.walk().filter { it.isFile }.map { it.name }.toList())
        assertTrue(abs.requests.isEmpty())
    }

    @Test fun `every name a download is given stays readable, a thousandth file and Arabic digits too`() {
        for (name in listOf("001.mp3", "1000.m4b", "٠٠١.mp3")) {
            assertEquals(store.dir(BOOK).resolve(name), store.file(BOOK, DownloadFile("1", name, 1, 0.0, 1.0)))
        }
    }

    private companion object {
        const val BOOK = "library://audiobook/3"
    }
}
