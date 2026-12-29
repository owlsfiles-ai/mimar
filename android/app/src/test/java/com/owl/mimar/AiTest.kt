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
}
