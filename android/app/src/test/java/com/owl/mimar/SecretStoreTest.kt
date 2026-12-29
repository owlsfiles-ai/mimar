// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import javax.crypto.KeyGenerator

class SecretStoreTest {
    private fun aesKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test fun roundTripAndNoPlaintext() {
        val key = aesKey(); val secret = "sk-test-مفتاح-1234567890"
        val enc = SecretCrypto.encrypt(key, secret)
        assertTrue(enc.startsWith("v1:"))
        assertFalse(enc.contains(secret))
        assertEquals(secret, SecretCrypto.decrypt(key, enc))
    }
    @Test fun randomIvEachTime() {
        val key = aesKey()
        assertNotEquals(SecretCrypto.encrypt(key, "same"),
                        SecretCrypto.encrypt(key, "same"))
    }
    @Test fun tamperAndWrongKeyRejected() {
        val key = aesKey(); val enc = SecretCrypto.encrypt(key, "sk-secret")
        val parts = enc.split(":").toMutableList()
        val ct = parts[2].toCharArray()
        ct[0] = if (ct[0] == 'A') 'B' else 'A'
        parts[2] = String(ct)
        assertNull(SecretCrypto.decrypt(key, parts.joinToString(":")))
        assertNull(SecretCrypto.decrypt(aesKey(), enc))
        assertNull(SecretCrypto.decrypt(key, "sk-secret"))      // نص صريح لا يُقبل
        assertNull(SecretCrypto.decrypt(key, "v1:!!:!!"))
        assertNull(SecretCrypto.decrypt(key, ""))
    }
}
