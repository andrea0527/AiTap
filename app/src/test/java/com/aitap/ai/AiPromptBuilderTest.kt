package com.aitap.ai

import com.aitap.ai.model.AiPromptBuilder
import com.aitap.ai.model.AiRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptBuilderTest {

    @Test
    fun repairsMissingArrayBracketBeforeEvents() {
        val raw = """{"quote": "Colpi di fortuna", "memories": [{"title": "Colpi di fortuna", "summary": "Una frase o un commento postato da un utente.", "highlights": ["Frase chiave estratta.", "Contenuto del post."], "category": "Personale", "tags": ["commento", "frase"]}, "events": [], "reminders": [], "confidence": 0.9}"""
        val res = AiPromptBuilder.parseResponse(raw, "Gemini Nano")
        assertTrue("Expected success=true, got error=${res.error}", res.success)
        assertEquals("Colpi di fortuna", res.extractedKeyInfo)
        assertEquals(1, res.memories.size)
        assertEquals("Colpi di fortuna", res.memories.first().title)
    }

    @Test
    fun repairsMissingArrayBracketWithExtraClosingBrace() {
        val raw = """{"extractedKeyInfo":"Che Bella","memories":[{"title":"Che Bella","summary":"Il titolo di un film o di un'opera menzionato nelle risposte.","highlights":["Titolo menzionato nelle risposte."]},"events":[],"reminders":[],"hasFutureEvents":false,"title":"Risposte a un post","summary":"Screenshot."}"""
        val res = AiPromptBuilder.parseResponse(raw, "Gemini Nano")
        assertTrue("Expected success=true, got error=${res.error}", res.success)
        assertEquals("Che Bella", res.memories.first().title)
    }

    @Test
    fun parsesLookupQueryRequestedByModel() {
        val raw = """{"context":"Someone asks for a title and another replies.","keep":"Colpi di fortuna","memories":[{"title":"Colpi di fortuna","summary":"Film citato nella risposta.","category":"Note","tags":["film"]}],"events":[],"reminders":[],"lookupQuery":"Colpi di fortuna film"}"""
        val res = AiPromptBuilder.parseResponse(raw, "Gemini Nano")
        assertTrue(res.success)
        assertEquals(1, res.memories.size)
        assertEquals("Colpi di fortuna", res.memories.first().title)
        assertEquals("Colpi di fortuna film", res.lookupQuery)
    }

    @Test
    fun parsesSingleKeyValueMemoryBlock() {
        val raw = """
            # risultato del modello
            TYPE: memory
            TITLE: Project Hail Mary
            SUMMARY: Libro di fantascienza citato nei commenti.
            CATEGORY: Note
            TAGS: libro, fantascienza
        """.trimIndent()

        val res = AiPromptBuilder.parseKeyValueResponse(raw, "Gemini Nano")

        assertTrue("Expected success=true, got error=${res.error}", res.success)
        assertEquals("Project Hail Mary", res.extractedKeyInfo)
        assertEquals("Libro di fantascienza citato nei commenti.", res.summary)
        assertEquals("Note", res.categorySuggested)
        assertEquals(listOf("libro", "fantascienza"), res.tags)
        assertEquals(1, res.memories.size)
        assertEquals("Project Hail Mary", res.memories.first().title)
        assertNull(res.lookupQuery)
        assertTrue(res.parsedEvents.isEmpty())
        assertTrue(res.allReminders.isEmpty())
    }

    @Test
    fun parsesMultipleKeyValueBlocksSeparatedByTripleDash() {
        val raw = """
            - type: event
            - title: Dentista
            Summary: Visita di controllo.
            start: 2026-12-28 10:00
            END: 2026-12-28T11:00:00
            LOCATION: Via Roma 5
            TAGS: salute, medico
            ---
            TYPE: reminder
            TITLE: Pagare la bolletta
            SUMMARY: Pagare la bolletta della luce.
            DUE: 2026-12-31T18:00:00
            LEAD_MIN: 60 minuti
            ---
            # blocco finale
            TYPE: memory
            TITLE: Pasta al limone
            SUMMARY: Ricetta con 300g di pasta, 1 limone e burro.
            CATEGORY: Ricette
            TAGS: #ricetta, pasta
            LOOKUP: Pasta al limone
        """.trimIndent()

        val res = AiPromptBuilder.parseKeyValueResponse(raw, "Gemini Nano")

        assertTrue("Expected success=true, got error=${res.error}", res.success)

        assertEquals(1, res.parsedEvents.size)
        val event = res.parsedEvents.first()
        assertEquals("Dentista", event.title)
        assertEquals("2026-12-28T10:00:00", event.startIsoDateTime)
        assertEquals("2026-12-28T11:00:00", event.endIsoDateTime)
        assertEquals("Via Roma 5", event.location)
        assertEquals("Visita di controllo.", event.notes)

        assertEquals(1, res.allReminders.size)
        val reminder = res.allReminders.first()
        assertEquals("Pagare la bolletta", reminder.title)
        assertEquals("2026-12-31T18:00:00", reminder.dueIsoDateTime)
        assertEquals(60, reminder.remindBeforeMinutes)
        assertEquals("Pagare la bolletta della luce.", reminder.reason)

        assertEquals(1, res.memories.size)
        val memory = res.memories.first()
        assertEquals("Pasta al limone", memory.title)
        assertEquals(listOf("ricetta", "pasta"), memory.tags)
        assertEquals("Pasta al limone", res.lookupQuery)
    }

    @Test
    fun recoversValidBlocksFromTruncatedResponse() {
        val raw = """
            TYPE: memory
            TITLE: Pasta al limone
            SUMMARY: Ricetta con 300g di pasta, 1 limone e burro.
            CATEGORY: Ricette
            TAGS: ricetta, pasta
            ---
            TYPE: event
            TITLE: Dentista
            START: 2026-12-28T10:00:00
            LOCATION: Via Ro
        """.trimIndent()

        val res = AiPromptBuilder.parseKeyValueResponse(raw, "Gemini Nano")

        assertTrue("Expected success=true, got error=${res.error}", res.success)
        assertEquals(1, res.memories.size)
        assertEquals("Pasta al limone", res.memories.first().title)
        assertEquals(1, res.parsedEvents.size)
        assertEquals("Dentista", res.parsedEvents.first().title)
        assertEquals("Via Ro", res.parsedEvents.first().location)
    }

    @Test
    fun truncatedTrailingBlockWithoutRequiredFieldsIsIgnored() {
        val raw = """
            TYPE: memory
            TITLE: Pasta al limone
            SUMMARY: Ricetta con 300g di pasta e burro
            ---
            TYPE: event
            TITLE: Den
            LOCATION: Via
        """.trimIndent()

        val res = AiPromptBuilder.parseKeyValueResponse(raw, "Gemini Nano")

        assertTrue("Expected success=true, got error=${res.error}", res.success)
        assertEquals(1, res.memories.size)
        assertEquals("Pasta al limone", res.memories.first().title)
        assertTrue(res.parsedEvents.isEmpty())
    }

    @Test
    fun handlesMissingPlaceholderAndValidLookupLine() {
        val noLookup = """
            TYPE: memory
            TITLE: Dune
            SUMMARY: Film di fantascienza.
        """.trimIndent()
        assertNull(AiPromptBuilder.parseKeyValueResponse(noLookup, "Gemini Nano").lookupQuery)

        val placeholderLookup = """
            TYPE: memory
            TITLE: Dune
            SUMMARY: Film di fantascienza.
            LOOKUP: null
        """.trimIndent()
        assertNull(AiPromptBuilder.parseKeyValueResponse(placeholderLookup, "Gemini Nano").lookupQuery)

        val validLookup = """
            TYPE: memory
            TITLE: Dune
            SUMMARY: Film di fantascienza.
            LOOKUP: Dune film 2021
        """.trimIndent()
        assertEquals(
            "Dune film 2021",
            AiPromptBuilder.parseKeyValueResponse(validLookup, "Gemini Nano").lookupQuery
        )
    }

    @Test
    fun keyValueParserFallsBackToJsonWhenResponseStartsWithBrace() {
        val raw = """{"memories":[{"title":"Dune","summary":"Film di fantascienza."}],"events":[],"reminders":[]}"""
        val res = AiPromptBuilder.parseKeyValueResponse(raw, "Gemini Nano")
        assertTrue("Expected success=true, got error=${res.error}", res.success)
        assertEquals(1, res.memories.size)
        assertEquals("Dune", res.memories.first().title)
    }

    @Test
    fun instructionUsesKeyValueFormatWithFewShotExamples() {
        val request = AiRequest(
            prompt = "App: Test",
            currentDateTime = "2026-12-23T12:00:00",
            systemTimezone = "Europe/Rome"
        )

        val prompt = AiPromptBuilder.buildInstruction(request, includeWebSearchRule = true)
        assertTrue(prompt.contains("TYPE: memory"))
        assertTrue(prompt.contains("Example 1"))
        assertTrue(prompt.contains("\n---\n"))
        assertTrue(prompt.contains("LOOKUP:"))
        assertTrue(prompt.contains("LEAD_MIN:"))

        val promptWithoutLookup = AiPromptBuilder.buildInstruction(request, includeWebSearchRule = false)
        assertFalse(promptWithoutLookup.contains("LOOKUP:"))
    }

    @Test
    fun freeformInstructionAndParsingReturnPlainText() {
        val request = AiRequest(prompt = "Descrivi il ritaglio.", freeform = true)
        val instruction = AiPromptBuilder.buildFreeformInstruction(request)
        assertTrue(instruction.contains("Descrivi il ritaglio."))
        assertFalse(instruction.contains("TYPE: memory"))

        val res = AiPromptBuilder.parseFreeformResponse("Un grafico con entrate e uscite.")
        assertTrue(res.success)
        assertEquals("Un grafico con entrate e uscite.", res.summary)
        assertEquals("Un grafico con entrate e uscite.", res.rawJson)
    }
}
