package io.github.hazymorning.amsel.data.downloads

import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.Proxy
import java.security.cert.CertificateException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbsClientTest {
    private val abs = FakeAbs()
    private val accounts = MemoryAbsAccounts()
    private val port = abs.url.substringAfterLast(':')

    @After fun close() = abs.close()

    /** Https fails with [failure] before connecting; [NAME] resolves to this phone, as a hostile DNS can make it. */
    private fun client(
        failure: IOException = ConnectException("Connection refused"),
        reachesHome: suspend () -> Boolean = { true },
    ) = AbsClient(
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .dns { host -> if (host == NAME) listOf(InetAddress.getLoopbackAddress()) else Dns.SYSTEM.lookup(host) }
            .addInterceptor { chain ->
                if (chain.request().url.isHttps) throw failure
                chain.proceed(chain.request())
            }
            .build(),
        accounts,
        reachesHome,
    )

    private fun reason(block: suspend () -> Unit): AbsException.Reason? = runBlocking {
        try {
            block()
            null
        } catch (e: AbsException) {
            e.reason
        }
    }

    @Test fun `a name off the home network is not tried over plain http, wherever its DNS points`() {
        assertEquals(AbsException.Reason.HttpsFailed, reason { client().signIn("$NAME:$port", "root", "pw") })
        assertTrue(abs.requests.toString(), abs.requests.isEmpty())
        assertNull(accounts.account.value)
        // Typed with http://, plain http is what the user asked for.
        runBlocking { client().signIn("http://$NAME:$port", "root", "pw") }
        assertEquals("http://$NAME:$port", accounts.account.value?.url)
    }

    @Test fun `a certificate the phone does not trust ends the sign-in, at a home address too`() {
        val forged = SSLHandshakeException("Handshake failed").apply { initCause(CertificateException("Untrusted")) }
        assertEquals(AbsException.Reason.Certificate, reason { client(forged).signIn("127.0.0.1:$port", "root", "pw") })
        assertTrue(abs.requests.toString(), abs.requests.isEmpty())
    }

    @Test fun `a home server that answers TLS in plain text is signed in to over plain http`() = runBlocking {
        // Audiobookshelf answers a TLS hello with a plain 400.
        client(SSLException("Unsupported or unrecognized SSL message")).signIn("127.0.0.1:$port", "root", "pw")
        assertEquals(abs.url, accounts.account.value?.url)
    }

    @Test fun `away from home plain http sends neither password nor token`() {
        val away = client(reachesHome = { false })
        assertEquals(AbsException.Reason.AwayFromHome, reason { away.signIn(abs.url, "root", "pw") })
        runBlocking { accounts.save(AbsAccount(abs.url, "root"), abs.refreshToken) }
        assertEquals(AbsException.Reason.AwayFromHome, reason { away.progress("book1", null) })
        assertEquals(AbsException.Reason.AwayFromHome, reason { away.saveProgress("book1", null, 61.5, 200.0, false) })
        assertEquals(AbsException.Reason.AwayFromHome, reason { away.file("book1", "1", 0).close() })
        assertTrue(abs.requests.toString(), abs.requests.isEmpty())
        // Back home, the same calls go out.
        assertNull(runBlocking { client().progress("book1", null) })
        assertTrue(abs.requests.toString(), "POST /auth/refresh" in abs.requests)
    }

    @Test fun `a renewed token that cannot be kept still serves`() = runBlocking {
        accounts.save(AbsAccount(abs.url, "root"), abs.refreshToken)
        accounts.full = true
        val client = client()
        repeat(2) { assertNull(client.progress("book1", null)) }
        assertEquals(1, abs.requests.count { it == "POST /auth/refresh" })
    }

    @Test fun `an https address needs no word about home`() {
        val asked = client(reachesHome = { error("Asked about home for https") })
        runBlocking { accounts.save(AbsAccount("https://$NAME", "root"), "refresh-0") }
        assertEquals(AbsException.Reason.Unreachable, reason { asked.progress("book1", null) })
    }

    @Test fun `an address typed without a scheme is tried with https, then plain http`() = runBlocking(Dispatchers.IO) {
        // This test server answers a TLS hello with silence, where Audiobookshelf says 400 at once.
        val quick = AbsClient(OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build(), accounts) { true }
        quick.signIn(abs.url.removePrefix("http://"), "root", "pw")
        assertEquals(abs.url, accounts.account.value?.url)
    }

    @Test fun `progress goes to Audiobookshelf and comes back`() = runBlocking {
        val client = client()
        client.signIn(abs.url, "root", "pw")
        client.saveProgress("book1", null, 61.5, 200.0, finished = false)
        assertTrue(abs.progress.orEmpty().contains("\"currentTime\":61.5"))
        assertEquals(61.5, client.progress("book1", null)?.currentTime ?: 0.0, 0.0)
    }

    private companion object {
        const val NAME = "books.example.test"
    }
}
