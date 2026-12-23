package io.github.hazymorning.amsel.data.downloads

import io.github.hazymorning.amsel.api.MaConnectionException
import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.ProviderMapping
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRepositoryTest {
    private val abs = FakeAbs()
    private val root: File = Files.createTempDirectory("downloads").toFile()
    private val accounts = MemoryAbsAccounts()
    private val client = AbsClient(OkHttpClient(), accounts, reachesHome = { true })
    private val network = FakeNetwork()
    private val wifiOnly = kotlinx.coroutines.flow.MutableStateFlow(false)
    private var started = 0

    private val items = mapOf(
        BOOK to item(BOOK, "audiobook", "book1"),
        EPISODE to item(EPISODE, "podcast_episode", "pod1 ep1"),
        TRACK to
            MediaItem(
                "7",
                "library",
                "Ein Lied",
                TRACK,
                "track",
                providerMappings = listOf(ProviderMapping("7", "filesystem_local")),
            ),
    )

    private var serverDown = false

    private val downloads =
        DownloadRepository(client, DownloadStore(root), network, wifiOnly, ::itemAt, { started++ }, { 1_000L })

    private fun itemAt(uri: String): MediaItem? {
        if (serverDown) throw MaConnectionException("offline")
        return items[uri]
    }

    @After fun close() {
        abs.close()
        root.deleteRecursively()
    }

    private fun item(uri: String, type: String, id: String) = MediaItem(
        id,
        "library",
        "Das dicke Buch",
        uri,
        type,
        duration = 200,
        providerMappings = listOf(ProviderMapping(id, "audiobookshelf", "audiobookshelf--a1")),
    )

    private fun signedIn(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.IO) {
        client.signIn(abs.url, "root", "pw")
        withTimeout(TIMEOUT_MS) { block() }
    }

    private suspend fun downloadsFrom(server: FakeAbs): DownloadRepository {
        val client = AbsClient(OkHttpClient(), MemoryAbsAccounts(), reachesHome = { true })
        client.signIn(server.url, "root", "pw")
        return DownloadRepository(client, DownloadStore(root), network, wifiOnly, ::itemAt, {}, { 1_000L })
    }

    private suspend fun CoroutineScope.running(downloads: DownloadRepository): Job {
        downloads.add(BOOK)
        val work = launch { downloads.work() }
        while (downloads.all.value[BOOK]?.state !is DownloadState.Running) delay(1)
        return work
    }

    @Test fun `a book downloads whole, its files in order with chapters and cover`() = signedIn {
        assertEquals(DownloadRepository.Added.Yes, downloads.add(BOOK))
        assertEquals(1, started)
        downloads.work()
        assertEquals(DownloadState.Done, downloads.all.value[BOOK]?.state)
        val manifest = downloads.manifest(BOOK) ?: error("not done")
        assertEquals(listOf("001.mp3", "002.mp3"), manifest.files.map { it.name })
        assertEquals(listOf(0.0, 100.0), manifest.files.map { it.startSec })
        assertEquals(listOf("Eins", "Zwei"), manifest.chapters.map { it.title })
        assertEquals(200.0, manifest.durationSec, 0.0)
        assertTrue(manifest.complete)
        assertNotNull(downloads.cover(BOOK))
        manifest.files.forEachIndexed { i, file ->
            assertArrayEquals(abs.files[i], downloads.file(BOOK, file).readBytes())
        }
    }

    @Test fun `a connection cut mid-file goes on where it stopped`() = signedIn {
        abs.cutAfter = 120_000
        downloads.add(BOOK)
        downloads.work()
        val manifest = downloads.manifest(BOOK) ?: error("not done")
        assertArrayEquals(abs.files[0], downloads.file(BOOK, manifest.files[0]).readBytes())
        assertTrue(abs.requests.toString(), abs.requests.any { it.endsWith("/file/1/download bytes=120000-") })
    }

    @Test fun `a part left by a restart is not fetched again`() = signedIn {
        val part = File(DownloadStore(root).dir(BOOK), "001.mp3.part")
        part.parentFile?.mkdirs()
        part.writeBytes(abs.files[0].copyOf(250_000))
        downloads.add(BOOK)
        downloads.work()
        assertTrue(abs.requests.toString(), abs.requests.any { it.endsWith("/file/1/download bytes=250000-") })
        val manifest = downloads.manifest(BOOK) ?: error("not done")
        assertArrayEquals(abs.files[0], downloads.file(BOOK, manifest.files[0]).readBytes())
    }

    @Test fun `a download whose stored manifest is lost still runs to its end`() = signedIn {
        downloads.add(BOOK)
        DownloadStore(root).remove(BOOK)
        downloads.work()
        assertEquals(DownloadState.Done, downloads.all.value[BOOK]?.state)
    }

    @Test fun `an access token that ran out is renewed, and the new refresh token kept`() = signedIn {
        abs.expireAccess()
        downloads.add(BOOK)
        downloads.work()
        assertEquals(DownloadState.Done, downloads.all.value[BOOK]?.state)
        assertEquals(abs.refreshToken, accounts.token)
        assertTrue(abs.requests.any { it == "POST /auth/refresh" })
    }

    @Test fun `a file the server refuses stops that download, and the account stays`() = signedIn {
        abs.refuseFiles = true
        downloads.add(BOOK)
        downloads.work()
        assertEquals(DownloadState.Failed(AbsException.Reason.Refused), downloads.all.value[BOOK]?.state)
        assertEquals(abs.url, accounts.account.value?.url)
    }

    @Test fun `on mobile data it waits for Wi-Fi`() = signedIn {
        wifiOnly.value = true
        network.unmetered.value = false
        downloads.add(BOOK)
        val work = async { downloads.work() }
        while (downloads.all.value[BOOK]?.state != DownloadState.Waiting(forWifi = true)) delay(10)
        assertTrue(abs.requests.none { it.contains("/download") })
        network.unmetered.value = true
        work.await()
        assertEquals(DownloadState.Done, downloads.all.value[BOOK]?.state)
    }

    @Test fun `an episode downloads its own file`() = signedIn {
        downloads.add(EPISODE)
        downloads.work()
        val manifest = downloads.manifest(EPISODE) ?: error("not done")
        assertEquals("ep1", manifest.absEpisodeId)
        assertEquals("Folge 1", manifest.title)
        assertEquals(listOf("001.m4a"), manifest.files.map { it.name })
    }

    @Test fun `an extension that is no plain word names the file audio, in its item's folder`() = signedIn {
        val store = DownloadStore(root.resolve("no_backup/downloads"))
        val downloads = DownloadRepository(client, store, network, wifiOnly, ::itemAt, {}, { 1_000L })
        for (ext in listOf("../../x", ".mp3/../../../../x")) {
            abs.ext = ext
            downloads.add(BOOK)
            downloads.work()
            assertEquals(listOf("001.audio", "002.audio"), downloads.manifest(BOOK)?.files?.map { it.name })
            val outside = root.walk().filter { it.isFile && !it.startsWith(store.dir(BOOK)) }
            assertEquals(emptyList<File>(), outside.toList())
            downloads.remove(BOOK)
        }
    }

    @Test fun `what is not from Audiobookshelf, or before signing in, is said so`() = runBlocking {
        assertEquals(DownloadRepository.Added.SignInFirst, downloads.add(BOOK))
        client.signIn(abs.url, "root", "pw")
        assertEquals(DownloadRepository.Added.NotFromAudiobookshelf, downloads.add(TRACK))
        assertEquals(0, started)
    }

    @Test fun `a removed download leaves nothing behind`() = signedIn {
        downloads.add(BOOK)
        downloads.work()
        downloads.remove(BOOK)
        assertEquals(null, downloads.all.value[BOOK]?.state)
        assertTrue(!DownloadStore(root).dir(BOOK).exists())
    }

    @Test fun `removing what waits for a network ends the work`() = signedIn {
        network.online.value = false
        repeat(50) {
            downloads.add(BOOK)
            val work = launch { downloads.work() }
            while (downloads.all.value[BOOK]?.state != DownloadState.Waiting(offline = true)) delay(1)
            downloads.remove(BOOK)
            work.join()
        }
    }

    @Test fun `a stopped download goes on without asking Music Assistant again`() = signedIn {
        abs.gone = true
        downloads.add(BOOK)
        downloads.work()
        assertEquals(DownloadState.Failed(AbsException.Reason.NotFound), downloads.all.value[BOOK]?.state)
        abs.gone = false
        serverDown = true
        assertEquals(DownloadRepository.Added.Yes, downloads.add(BOOK))
        downloads.work()
        assertEquals(DownloadState.Done, downloads.all.value[BOOK]?.state)
        assertEquals("Das dicke Buch", downloads.all.value[BOOK]?.manifest?.title)
    }

    @Test fun `a download stopped with its service waits, and goes on at the next start`() = signedIn {
        FakeAbs(listOf(FakeAbs.bytes(2_000_000, 1))).use { slow ->
            slow.chunkDelayMs = 10
            val downloads = downloadsFrom(slow)
            val work = running(downloads)
            work.cancelAndJoin()
            assertEquals(DownloadState.Waiting(), downloads.all.value[BOOK]?.state)
            slow.chunkDelayMs = 0
            downloads.work()
            assertEquals(DownloadState.Done, downloads.all.value[BOOK]?.state)
            assertTrue(slow.requests.toString(), slow.requests.any { it.contains("/download bytes=") })
        }
    }

    @Test fun `a download stopped while a read still waits is taken up again`() = signedIn {
        FakeAbs(listOf(FakeAbs.bytes(FIRST_SHOWN + 1, 1))).use { held ->
            held.holdAt = FIRST_SHOWN
            val downloads = downloadsFrom(held)
            val work = running(downloads)
            work.cancel()
            delay(50)
            held.release()
            work.join()
            assertEquals(DownloadState.Waiting(), downloads.all.value[BOOK]?.state)
            downloads.work()
            assertEquals(DownloadState.Done, downloads.all.value[BOOK]?.state)
        }
    }

    @Test fun `Music Assistant out of reach is said so, not a crash`() = signedIn {
        serverDown = true
        assertEquals(DownloadRepository.Added.NotFound, downloads.add(BOOK))
        assertEquals(null, downloads.all.value[BOOK]?.state)
    }

    @Test fun `signing out of Music Assistant leaves no download behind`() = signedIn {
        downloads.add(BOOK)
        downloads.add(EPISODE)
        downloads.work()
        downloads.clear()
        assertTrue(downloads.all.value.isEmpty())
        assertTrue(root.walk().none { it.isFile })
    }

    private companion object {
        const val BOOK = "library://audiobook/3"
        const val EPISODE = "library://podcast_episode/9"
        const val TRACK = "library://track/7"
        const val TIMEOUT_MS = 30_000L

        /** Bytes until a download first shows how far it is. */
        const val FIRST_SHOWN = 512 * 1024
    }
}
