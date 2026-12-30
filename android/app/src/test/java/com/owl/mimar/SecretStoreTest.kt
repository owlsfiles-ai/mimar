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

    private fun fakePrefs(data: MutableMap<String, Any?>, failCommit: Boolean = false): KeyPrefs = object : KeyPrefs {
        override fun contains(k: String) = data.containsKey(k)
        override fun get(k: String) = data[k] as String?
        override fun put(k: String, v: String): Boolean {
            if (failCommit) return false
            data[k] = v
            return true
        }
        override fun clearKeys() {
            data.remove(AiKeyStore.PREF_ENC)
            data.remove(AiKeyStore.PREF_LEGACY)
        }
    }

    @Test fun migrateKeyOutOfBackedUpSettings() {
        val enc = SecretCrypto.encrypt(aesKey(), "sk-secret")
        val settings = mutableMapOf<String, Any?>("lang" to "ar", "numerals" to "western",
            AiKeyStore.PREF_ENC to enc, AiKeyStore.PREF_LEGACY to "old")
        val secret = mutableMapOf<String, Any?>()
        KeyMigration.migrate(fakePrefs(settings), fakePrefs(secret)) { throw AssertionError("unexpected legacy") }
        assertEquals(mapOf<String, Any?>("lang" to "ar", "numerals" to "western"), settings)
        assertEquals(enc, secret[AiKeyStore.PREF_ENC])
        assertFalse(secret.containsKey(AiKeyStore.PREF_LEGACY))
        KeyMigration.migrate(fakePrefs(settings), fakePrefs(secret)) { throw AssertionError("unexpected legacy") }
        assertEquals(enc, secret[AiKeyStore.PREF_ENC])
    }

    @Test fun migrationKeepsExistingSecretAndOriginalOnFailure() {
        val settings = mutableMapOf<String, Any?>("lang" to "en", AiKeyStore.PREF_ENC to "older")
        val secret = mutableMapOf<String, Any?>(AiKeyStore.PREF_ENC to "newer")
        KeyMigration.migrate(fakePrefs(settings), fakePrefs(secret)) { throw AssertionError("unexpected legacy") }
        assertEquals("newer", secret[AiKeyStore.PREF_ENC])
        assertFalse(settings.containsKey(AiKeyStore.PREF_ENC))

        settings[AiKeyStore.PREF_ENC] = "keep"
        val empty = mutableMapOf<String, Any?>()
        KeyMigration.migrate(fakePrefs(settings), fakePrefs(empty, failCommit = true)) { throw AssertionError("unexpected legacy") }
        assertEquals("keep", settings[AiKeyStore.PREF_ENC])
        assertEquals("en", settings["lang"])
    }

    @Test fun migrationEncryptsLegacyPlaintextBeforeRemovingIt() {
        val settings = mutableMapOf<String, Any?>("lang" to "ar", AiKeyStore.PREF_LEGACY to "plain")
        val secret = mutableMapOf<String, Any?>()
        val key = aesKey()
        KeyMigration.migrate(fakePrefs(settings), fakePrefs(secret)) { value ->
            secret[AiKeyStore.PREF_ENC] = SecretCrypto.encrypt(key, value)
            true
        }
        assertEquals(mapOf<String, Any?>("lang" to "ar"), settings)
        assertEquals("plain", SecretCrypto.decrypt(key, secret[AiKeyStore.PREF_ENC] as String))
    }

    @Test fun backupRulesExcludeOnlySecretStore() {
        fun xml(path: String): org.w3c.dom.Document {
            val f = java.io.File(path)
            assertTrue(f.absolutePath, f.isFile)
            val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = true
            return factory.newDocumentBuilder().parse(f)
        }
        val manifest = xml("app/src/main/AndroidManifest.xml")
        val app = manifest.getElementsByTagName("application").item(0) as org.w3c.dom.Element
        val ns = "http://schemas.android.com/apk/res/android"
        assertEquals("true", app.getAttributeNS(ns, "allowBackup"))
        assertEquals("@xml/backup_rules", app.getAttributeNS(ns, "fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", app.getAttributeNS(ns, "dataExtractionRules"))

        val old = xml("app/src/main/res/xml/backup_rules.xml")
        val newer = xml("app/src/main/res/xml/data_extraction_rules.xml")
        val sections = listOf(
            old.documentElement,
            newer.getElementsByTagName("cloud-backup").item(0) as org.w3c.dom.Element,
            newer.getElementsByTagName("device-transfer").item(0) as org.w3c.dom.Element)
        for (section in sections) {
            assertEquals(0, section.getElementsByTagName("include").length)
            val ex = section.getElementsByTagName("exclude")
            val paths = (0 until ex.length).map {
                val e = ex.item(it) as org.w3c.dom.Element
                assertEquals("sharedpref", e.getAttribute("domain"))
                e.getAttribute("path")
            }
            assertTrue(paths.contains(AiKeyStore.STORE_NAME + ".xml"))
            assertTrue(paths.all { it.startsWith(AiKeyStore.STORE_NAME + ".") })
        }
    }
}
