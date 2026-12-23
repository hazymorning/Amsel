package io.github.hazymorning.amsel.data

import java.io.IOException
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TokenCipherTest {
    // There is no Keystore here, as on a phone whose Keystore fails.
    private val cipher = KeystoreTokenCipher()

    @Test fun aFailingKeystoreCountsAsNotStored() {
        assertThrows(IOException::class.java) { cipher.seal("token") }
        assertNull(cipher.open("c2VhbGVkIGJlZm9yZQ=="))
    }
}
