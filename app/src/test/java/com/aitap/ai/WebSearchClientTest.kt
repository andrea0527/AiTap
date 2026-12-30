package com.aitap.ai

import com.aitap.ai.web.WebSearchClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchClientTest {

    @Test
    fun duckDuckGo_parser_extracts_title_and_snippet() {
        val html = """
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com">Cos&#x27;è il codice <b>M12T</b></a>
            <a class="result__snippet" href="x">Connettore circolare per l&#x27;alimentazione <b>e</b> i motori.</a>
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org">Secondo risultato</a>
            <div class="result__snippet">Altro estratto &amp; dettagli</div>
        """.trimIndent()

        val results = WebSearchClient.parseDuckDuckGoHtml(html, 3)

        assertEquals(2, results.size)
        assertEquals("Cos'è il codice M12T", results[0].title)
        assertEquals("Connettore circolare per l'alimentazione e i motori.", results[0].snippet)
        assertEquals("Altro estratto & dettagli", results[1].snippet)
    }

    @Test
    fun google_parser_skips_js_interstitial() {
        val html = "<html><body><noscript>enablejs</noscript></body></html>"
        assertTrue(WebSearchClient.parseGoogleHtml(html, 3).isEmpty())
    }

    @Test
    fun google_parser_reads_results_when_present() {
        val html = """
            <a href="/url?q=https://example.com/a&amp;sa=U">Titolo uno</a>
            <div class="VwiC3b">Primo estratto</div>
            <a href="/url?q=https://example.org/b&amp;sa=U">Titolo due</a>
            <div class="VwiC3b">Secondo estratto</div>
        """.trimIndent()

        val results = WebSearchClient.parseGoogleHtml(html, 3)

        assertEquals(2, results.size)
        assertEquals("Titolo uno", results[0].title)
        assertEquals("Primo estratto", results[0].snippet)
        assertEquals("Titolo due", results[1].title)
    }

    @Test
    fun bing_parser_reads_organic_blocks() {
        val html = """
            <ol id="b_results">
              <li class="b_algo"><h2><a href="https://example.com">Prova <b>M12T</b></a></h2>
                <p>Estratto di prova per il codice.</p></li>
              <li class="b_algo"><h2><a href="https://example.org">Altro</a></h2>
                <p>Secondo estratto.</p></li>
            </ol>
        """.trimIndent()

        val results = WebSearchClient.parseBingHtml(html, 3)

        assertEquals(2, results.size)
        assertEquals("Prova M12T", results[0].title)
        assertEquals("Estratto di prova per il codice.", results[0].snippet)
        assertEquals("Secondo estratto.", results[1].snippet)
    }

    @Test
    fun formatForPrompt_limits_entries_and_lines() {
        val results = listOf(
            com.aitap.ai.web.WebSearchResult("Uno", "primo"),
            com.aitap.ai.web.WebSearchResult("Due", ""),
            com.aitap.ai.web.WebSearchResult("Tre", "terzo"),
            com.aitap.ai.web.WebSearchResult("Quattro", "quarto")
        )
        val text = WebSearchClient.formatForPrompt(results, maxResults = 3)
        val lines = text.lines()
        assertEquals(3, lines.size)
        assertEquals("1. Uno — primo", lines[0])
        assertEquals("2. Due", lines[1])
    }

    @Test
    fun cleanSnippet_removesPrefixes_titleRepetition_andLimitsToOneLine() {
        val cleaned = WebSearchClient.cleanSnippet(
            title = "Dune",
            snippet = "- Wikipedia\nDune è un film di fantascienza del 2021 diretto da Denis Villeneuve, basato sull'omonimo romanzo di Frank Herbert e interpretato da Timothée Chalamet."
        )
        assertTrue(cleaned.startsWith("è un film"))
        assertTrue(!cleaned.contains("\n"))
        assertTrue(cleaned.length <= 110)
        assertTrue(cleaned.endsWith("…"))

        val withSource = WebSearchClient.cleanSnippet("Project Hail Mary", "Project Hail Mary: Wikipedia - Romanzo di Andy Weir del 2021.")
        assertTrue(withSource.startsWith("Romanzo di Andy Weir"))
        assertTrue(withSource.length <= 110)
    }
}
