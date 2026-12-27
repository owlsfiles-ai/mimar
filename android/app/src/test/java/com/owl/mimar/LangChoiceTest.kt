// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test

/** منطق اختيار اللغة: تلقائية تتبع الجهاز، ويدوي محفوظ يتقدّم. */
class LangChoiceTest {
    @Test fun twentySupported() {
        assertEquals(20, LangChoice.SUPPORTED.size)
        assertEquals(20, LangChoice.SUPPORTED.toSet().size)
        assertTrue(LangChoice.SUPPORTED.containsAll(listOf(
            "ar","en","fr","de","es","ur","id","fa","ps","tr","pt",
            "zh-CN","zh-TW","ja","ko","fil","bn","ru","sw","hi")))
    }
    @Test fun defaultFollowsDevice() {
        assertEquals("ar", LangChoice.resolve(null, listOf("ar-EG")))
        assertEquals("fr", LangChoice.resolve(null, listOf("fr-FR")))
        assertEquals("ur", LangChoice.resolve(LangChoice.AUTO, listOf("ur-PK")))
        assertEquals("hi", LangChoice.resolve("auto", listOf("hi-IN")))
    }
    @Test fun unsupportedDeviceFallsToEnglish() {
        assertEquals("en", LangChoice.resolve(null, listOf("he-IL")))
        assertEquals("en", LangChoice.resolve(null, listOf("it-IT", "nl-NL")))
        assertEquals("en", LangChoice.resolve(null, emptyList()))
        assertEquals("en", LangChoice.resolve(null, listOf("", "  ")))
    }
    @Test fun devicePreferenceOrderRespected() {
        // أول لغة جهاز مدعومة بترتيب النظام، لا أول مدعومة في قائمتنا
        assertEquals("de", LangChoice.resolve(null, listOf("it-IT", "de-DE", "ar-EG")))
        assertEquals("ar", LangChoice.resolve(null, listOf("ar-MA", "fr-FR")))
    }
    @Test fun manualSavedWinsOverDevice() {
        assertEquals("tr", LangChoice.resolve("tr", listOf("ar-EG")))
        assertEquals("zh-TW", LangChoice.resolve("zh-TW", listOf("en-US")))
        assertTrue(LangChoice.isManual("ps"))
        assertFalse(LangChoice.isManual(null))
        assertFalse(LangChoice.isManual(LangChoice.AUTO))
    }
    @Test fun corruptSavedTreatedAsAuto() {
        assertEquals("es", LangChoice.resolve("xx", listOf("es-ES")))
        assertEquals("en", LangChoice.resolve("ar-EG", listOf("it-IT")))
        assertEquals("en", LangChoice.resolve("", emptyList()))
    }
    @Test fun chineseVariants() {
        assertEquals("zh-CN", LangChoice.resolve(null, listOf("zh-CN")))
        assertEquals("zh-CN", LangChoice.resolve(null, listOf("zh-Hans-CN")))
        assertEquals("zh-CN", LangChoice.resolve(null, listOf("zh")))
        assertEquals("zh-CN", LangChoice.resolve(null, listOf("zh-SG")))
        assertEquals("zh-TW", LangChoice.resolve(null, listOf("zh-TW")))
        assertEquals("zh-TW", LangChoice.resolve(null, listOf("zh-Hant-TW")))
        assertEquals("zh-TW", LangChoice.resolve(null, listOf("zh-HK")))
        assertEquals("zh-TW", LangChoice.resolve(null, listOf("zh-Hant")))
    }
    @Test fun legacyAndRegionalCodes() {
        assertEquals("id", LangChoice.resolve(null, listOf("in-ID"))) // رمز جافا القديم
        assertEquals("fil", LangChoice.resolve(null, listOf("tl-PH")))
        assertEquals("fil", LangChoice.resolve(null, listOf("fil-PH")))
        assertEquals("pt", LangChoice.resolve(null, listOf("pt-BR")))
        assertEquals("es", LangChoice.resolve(null, listOf("es-419")))
        assertEquals("sw", LangChoice.resolve(null, listOf("sw-KE")))
        assertEquals("bn", LangChoice.resolve(null, listOf("bn_BD")))
    }
    @Test fun rtlLanguages() {
        for (c in listOf("ar", "ur", "fa", "ps")) assertTrue(c, LangChoice.isRtl(c))
        for (c in LangChoice.SUPPORTED - LangChoice.RTL) assertFalse(c, LangChoice.isRtl(c))
    }
}
