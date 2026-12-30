// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/* حفظ مفتاح API مشفّرًا: AES-256-GCM بمفتاح داخل Android Keystore لا
   يغادر الجهاز ولا يُنسخ احتياطيًا؛ لا يُحفظ في التفضيلات إلا النص
   المشفّر (ai_key_enc). بلا تبعية AndroidX لأن البناء يدوي بلا Gradle.
   إن تعذّر Keystore فالمفتاح للجلسة فقط ولا يُكتب نصًا صريحًا أبدًا،
   كما في نسخة الحاسوب (safeStorage). */

/** منطق التشفير النقي، قابل لاختبارات الوحدة على JVM. */
object SecretCrypto {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128

    /** الصيغة: v1:<base64 iv>:<base64 ciphertext+tag> — IV عشوائي لكل مرة. */
    fun encrypt(key: SecretKey, plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val enc = Base64.getEncoder()
        return "v1:" + enc.encodeToString(cipher.iv) + ":" + enc.encodeToString(ct)
    }

    /** null عند أي عبث أو مفتاح خاطئ أو صيغة فاسدة (GCM يتحقق من السلامة). */
    fun decrypt(key: SecretKey, encoded: String): String? = runCatching {
        val parts = encoded.split(":")
        require(parts.size == 3 && parts[0] == "v1")
        val dec = Base64.getDecoder()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key,
            GCMParameterSpec(TAG_BITS, dec.decode(parts[1])))
        String(cipher.doFinal(dec.decode(parts[2])), Charsets.UTF_8)
    }.getOrNull()
}

interface KeyPrefs {
    fun contains(k: String): Boolean
    fun get(k: String): String?
    fun put(k: String, v: String): Boolean
    fun clearKeys()
}

object KeyMigration {
    fun migrate(settings: KeyPrefs, secret: KeyPrefs, saveLegacy: (String) -> Boolean) {
        val e = AiKeyStore.PREF_ENC
        val l = AiKeyStore.PREF_LEGACY
        if (!settings.contains(e) && !settings.contains(l)) return
        val enc = settings.get(e)
        val legacy = settings.get(l)
        if (secret.get(e).isNullOrBlank()) {
            if (!enc.isNullOrBlank()) {
                // إن فشلت الكتابة يبقى الأصل لإعادة المحاولة، ولا يُفقد مفتاح المستخدم.
                if (!secret.put(e, enc)) return
            } else if (!legacy.isNullOrBlank()) {
                saveLegacy(legacy)
            }
        }
        settings.clearKeys()
    }
}

object AiKeyStore {
    private const val ALIAS = "mimar_ai_key_v1"
    const val PREF_ENC = "ai_key_enc"
    const val PREF_LEGACY = "ai_key" // نص صريح قبل هذا الإصلاح؛ يُرحَّل ويُحذف

    /** ملف مستقل يُستثنى من النسخ الاحتياطي؛ بقية إعدادات المستخدم تبقى في «mimar». */
    const val STORE_NAME = "mimar_secrets"

    fun secrets(ctx: android.content.Context): SharedPreferences {
        val secret = ctx.getSharedPreferences(STORE_NAME, android.content.Context.MODE_PRIVATE)
        migrate(ctx.getSharedPreferences("mimar", android.content.Context.MODE_PRIVATE), secret)
        return secret
    }

    private fun adapter(p: SharedPreferences): KeyPrefs = object : KeyPrefs {
        override fun contains(k: String) = p.contains(k)
        override fun get(k: String): String? = p.getString(k, null)
        override fun put(k: String, v: String) = p.edit().putString(k, v).commit()
        override fun clearKeys() {
            p.edit().remove(PREF_ENC).remove(PREF_LEGACY).commit()
        }
    }

    /** ينقل المفتاح من ملف الإعدادات المشمول بالنسخ الاحتياطي إلى الملف المستثنى. */
    fun migrate(settings: SharedPreferences, secret: SharedPreferences) {
        KeyMigration.migrate(adapter(settings), adapter(secret)) { legacy -> save(secret, legacy) }
    }

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return gen.generateKey()
    }

    /** قراءة المفتاح مع ترحيل أي نص صريح قديم إلى المشفّر وحذفه فورًا. */
    fun load(prefs: SharedPreferences): String {
        val enc = prefs.getString(PREF_ENC, null)
        if (!enc.isNullOrBlank()) {
            val plain = runCatching { SecretCrypto.decrypt(keystoreKey(), enc) }.getOrNull()
            if (plain != null) {
                if (prefs.contains(PREF_LEGACY))
                    prefs.edit().remove(PREF_LEGACY).commit()
                return plain
            }
            // مفتاح Keystore أُبطل أو نسخة احتياطية على جهاز آخر: امسح
            // المشفّر غير القابل للفك وأي نص صريح، واطلب الإدخال من جديد.
            prefs.edit().remove(PREF_ENC).remove(PREF_LEGACY).commit()
            return ""
        }
        val legacy = prefs.getString(PREF_LEGACY, "") ?: ""
        if (legacy.isBlank()) return ""
        return if (save(prefs, legacy)) legacy
        else legacy // تعذّر التشفير: حُذف النص الصريح، ويبقى للجلسة فقط
    }

    /** true إن حُفظ مشفّرًا؛ false يعني للجلسة فقط (لا نص صريح على القرص). */
    fun save(prefs: SharedPreferences, plain: String): Boolean {
        if (plain.isBlank()) {
            prefs.edit().remove(PREF_ENC).remove(PREF_LEGACY).commit()
            return true
        }
        return runCatching {
            val enc = SecretCrypto.encrypt(keystoreKey(), plain)
            prefs.edit().putString(PREF_ENC, enc).remove(PREF_LEGACY).commit()
        }.getOrElse {
            prefs.edit().remove(PREF_ENC).remove(PREF_LEGACY).commit()
            false
        }
    }
}
