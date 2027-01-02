package com.aitap.ai.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ByokApiEngineTest {

    @Test
    fun extractJsonFieldReadsOpenAiChoicesContent() {
        val raw = """{"choices":[{"message":{"role":"assistant","content":"{\"title\":\"T\",\"memories\":[]}"}}]}"""
        assertEquals("{\"title\":\"T\",\"memories\":[]}", extractJsonField(raw, "choices[0].message.content"))
    }

    @Test
    fun extractJsonFieldReadsGeminiCandidatesText() {
        val raw = """{"candidates":[{"content":{"parts":[{"text":"testo della risposta"}]}}]}"""
        assertEquals("testo della risposta", extractJsonField(raw, "candidates[0].content.parts[0].text"))
    }

    @Test
    fun extractJsonFieldReadsAnthropicContentText() {
        val raw = """{"content":[{"type":"text","text":"ancora una risposta"}]}"""
        assertEquals("ancora una risposta", extractJsonField(raw, "content[0].text"))
    }

    @Test
    fun extractJsonFieldUsesFirstElementOfArray() {
        val raw = """{"choices":[{"message":{"content":"primo"}},{"message":{"content":"secondo"}}]}"""
        assertEquals("primo", extractJsonField(raw, "choices[0].message.content"))
    }

    @Test
    fun extractJsonFieldReturnsEmptyWhenArrayIsEmpty() {
        assertEquals("", extractJsonField("""{"choices":[]}""", "choices[0].message.content"))
    }

    @Test
    fun extractJsonFieldReturnsEmptyWhenFieldIsMissing() {
        assertEquals("", extractJsonField("""{"choices":[{"message":{}}]}""", "choices[0].message.content"))
    }

    @Test
    fun extractJsonFieldReturnsEmptyOnInvalidJson() {
        assertEquals("", extractJsonField("not json", "choices[0].message.content"))
    }
}
