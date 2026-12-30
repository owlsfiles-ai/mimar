// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test

class AiTest {
    @Test fun allRoutesPresent() {
        val ids = AI_PROVIDERS.map { it.id }
        for (id in listOf("openai","anthropic","gemini","deepseek","groq","openrouter",
            "mistral","xai","ollama","lmstudio","custom","manual"))
            assertTrue(id, id in ids)
        assertFalse(aiProvider("ollama").needsKey)
        assertFalse(aiProvider("manual").needsKey)
        assertTrue(aiProvider("openai").needsKey)
    }
    @Test fun promptDocumentsActions() {
        val p = aiSystemPrompt()
        for (t in listOf("line","polyline","rect","circle","point","text"))
            assertTrue(t, p.contains("\"$t\""))
    }
    @Test fun actionsToOverlays() {
        val ov = aiActionsToOverlays(listOf(
            AiAction("rect", listOf(Pt(0.0,0.0), Pt(10.0,5.0))),
            AiAction("circle", listOf(Pt(5.0,2.5)), radius = 2.0),
            AiAction("text", listOf(Pt(1.0,1.0)), text = "باب")))
        assertEquals(3, ov.size)
        assertEquals("rect", ov[0].kind)
        assertEquals(7.0, ov[1].pts[1].x, 1e-9)
        assertEquals("باب", ov[2].text)
    }

    @Test fun cleartextGate() {
        // https عام بالمفتاح: مسموح دائمًا
        assertNull(aiCheckBaseUrl("https://api.openai.com/v1", true))
        // http عام: مرفوض ولو بلا مفتاح
        assertTrue(aiCheckBaseUrl("http://api.example.com/v1", false)!!.startsWith("CLEARTEXT_BLOCKED"))
        assertTrue(aiCheckBaseUrl("http://8.8.8.8/v1", false)!!.startsWith("CLEARTEXT_BLOCKED"))
        assertTrue(aiCheckBaseUrl("http://172.32.0.1:11434", false)!!.startsWith("CLEARTEXT_BLOCKED"))
        // صيغ IP مموّهة لعنوان عام لا تمر كاسم محلي
        assertNotNull(aiCheckBaseUrl("http://2130706433/v1", false))
        assertNotNull(aiCheckBaseUrl("http://0x08080808/v1", false))
        // خدعة userinfo: المضيف الحقيقي هو العام
        assertNotNull(aiCheckBaseUrl("http://192.168.1.1@evil.example/v1", false))
        // محلي بلا مفتاح: Ollama/LM Studio على الشبكة يبقى يعمل
        assertNull(aiCheckBaseUrl("http://192.168.1.5:11434", false))
        assertNull(aiCheckBaseUrl("http://10.0.0.9:1234/v1", false))
        assertNull(aiCheckBaseUrl("http://172.16.0.9:11434", false))
        assertNull(aiCheckBaseUrl("http://my-pc.local:11434", false))
        assertNull(aiCheckBaseUrl("http://my-pc:11434", false))
        assertNull(aiCheckBaseUrl("http://[fd00::1]:11434", false))
        // المفتاح فوق http: loopback فقط
        assertNull(aiCheckBaseUrl("http://localhost:1234/v1", true))
        assertNull(aiCheckBaseUrl("http://127.0.0.1:1234/v1", true))
        assertNull(aiCheckBaseUrl("http://10.0.2.2:1234/v1", true))
        assertTrue(aiCheckBaseUrl("http://192.168.1.5:1234/v1", true)!!.startsWith("KEY_OVER_CLEARTEXT"))
        // مخططات أخرى وعناوين فاسدة
        assertNotNull(aiCheckBaseUrl("ftp://192.168.1.5/v1", false))
        assertNotNull(aiCheckBaseUrl("not a url", false))
    }
    @Test fun buildRequestEnforcesGateWithoutBreakingRoutes() {
        // org.json غير موجود على JVM الاختبار، فلا نستدعي مسار نجاح
        // aiBuildRequest هنا؛ نجاح الطرق مثبت في aiCheckBaseUrl أعلاه
        // واختبارات الحاسوب. الرفض يحدث قبل بناء أي JSON.
        assertFalse(aiKeyWillBeSent(AiConfig("ollama", key = "k")))
        assertTrue(aiKeyWillBeSent(AiConfig("openai", key = "k")))
        assertFalse(aiKeyWillBeSent(AiConfig("openai")))
        try {
            aiBuildRequest(AiConfig("custom", base = "http://api.example.com/v1",
                model = "m", key = "k"), listOf("user" to "hi"))
            fail("cleartext public must throw")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.startsWith("CLEARTEXT_BLOCKED")) }
    }
    @Test fun ipv6PrefixAndBoundedReader() {
        assertNull(aiCheckBaseUrl("http://[fe80::1]:11434", false))
        assertNotNull(aiCheckBaseUrl("http://[fc:1::1]:11434", false))
        assertEquals("ok", aiReadBounded(java.io.ByteArrayInputStream("ok".toByteArray()), 16))
        try {
            aiReadBounded(java.io.ByteArrayInputStream(ByteArray(32)), 16)
            fail("oversized response must throw")
        } catch (e: IllegalStateException) {
            assertEquals("RESPONSE_TOO_LARGE", e.message)
        }
    }
}
