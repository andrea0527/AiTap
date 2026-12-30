package com.aitap.ai.web

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Risultato sintetico di una ricerca web: solo titolo e breve estratto,
 * senza HTML né contenuto completo della pagina.
 */
data class WebSearchResult(
    val title: String,
    val snippet: String
)

/** Esito di una ricerca breve: motore usato e risultati (max 3). */
data class WebSearchResponse(
    val source: String,
    val results: List<WebSearchResult>
)

/**
 * Ricerca web breve e "usa e getta" per Gemini Nano.
 *
 * Serve solo a confermare cosa sia un contenuto che il modello on-device non
 * riconosce (logo, prodotto, sigla, luogo poco noto). Prova prima Google,
 * poi DuckDuckGo HTML e infine Bing come fallback quando il primo endpoint
 * non restituisce risultati parsabili (ad esempio interstitial JS o CAPTCHA).
 *
 * Non vengono salvati cookie né cronologia: ogni richiesta è indipendente,
 * con timeout brevi e un massimo di 3 risultati da poche righe ciascuno.
 */
object WebSearchClient {

    private const val MAX_QUERY_LENGTH = 120
    private const val MAX_RESULTS = 3

    private const val USER_AGENT_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/122.0 Safari/537.36"
    private const val USER_AGENT_MOBILE =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"

    /**
     * Esegue una ricerca breve e restituisce al massimo [maxResults] risultati.
     * Non lancia eccezioni: in caso di rete assente o risposte non parsabili
     * restituisce una risposta vuota con fonte "nessuna".
     */
    suspend fun briefSearch(
        query: String,
        maxResults: Int = MAX_RESULTS
    ): WebSearchResponse = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().replace(Regex("\\s+"), " ").take(MAX_QUERY_LENGTH)
        if (cleanQuery.isBlank()) return@withContext WebSearchResponse("nessuna", emptyList())
        val limit = maxResults.coerceIn(1, MAX_RESULTS)
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")

        // 1. Google (HTML essenziale). Spesso serve JS: se non parsabile si passa oltre.
        val googleHtml = runCatching {
            httpGet(
                "https://www.google.com/search?q=$encoded&hl=it&num=$limit&gbv=1",
                USER_AGENT_DESKTOP
            )
        }.getOrNull()
        if (googleHtml != null) {
            val results = parseGoogleHtml(googleHtml, limit)
            if (results.isNotEmpty()) {
                Timber.i("WebSearchClient: %d risultati da Google per '%s'", results.size, cleanQuery)
                return@withContext WebSearchResponse("Google", results)
            }
        }

        // 2. DuckDuckGo HTML (leggero, senza JavaScript).
        val ddgHtml = runCatching {
            httpGet(
                "https://html.duckduckgo.com/html/?q=$encoded&kl=it-it",
                USER_AGENT_MOBILE
            )
        }.getOrNull()
        if (ddgHtml != null) {
            val results = parseDuckDuckGoHtml(ddgHtml, limit)
            if (results.isNotEmpty()) {
                Timber.i("WebSearchClient: %d risultati da DuckDuckGo per '%s'", results.size, cleanQuery)
                return@withContext WebSearchResponse("DuckDuckGo", results)
            }
        }

        // 3. Bing come ultimo fallback.
        val bingHtml = runCatching {
            httpGet(
                "https://www.bing.com/search?q=$encoded&setlang=it&count=$limit",
                USER_AGENT_DESKTOP
            )
        }.getOrNull()
        if (bingHtml != null) {
            val results = parseBingHtml(bingHtml, limit)
            if (results.isNotEmpty()) {
                Timber.i("WebSearchClient: %d risultati da Bing per '%s'", results.size, cleanQuery)
                return@withContext WebSearchResponse("Bing", results)
            }
        }

        Timber.i("WebSearchClient: nessun risultato per '%s'", cleanQuery)
        WebSearchResponse("nessuna", emptyList())
    }

    /** Formatta i risultati in poche righe compatte da aggiungere al prompt di Nano. */
    fun formatForPrompt(results: List<WebSearchResult>, maxResults: Int = MAX_RESULTS): String {
        return results.take(maxResults).mapIndexed { index, result ->
            val title = result.title.trim().take(120)
            val snippet = result.snippet.trim().take(240)
            if (snippet.isBlank()) {
                "${index + 1}. $title"
            } else {
                "${index + 1}. $title — $snippet"
            }
        }.joinToString("\n")
    }

    private const val SOURCE_NAMES =
        "wikipedia|wikinotizie|wikiquote|wikizionario|wikibooks|wikidata|treccani|imdb|mymovies|filmtv|" +
            "comingsoon|rottentomatoes|rotten\\s+tomatoes|metacritic|youtube|spotify|amazon|google\\s+play|" +
            "fandom|reddit|quora|giallozafferano|cookist|buttalo|gambero\\s+rosso|la\\s+cucina\\s+italiana|" +
            "sale\\s*&\\s*pepe|origano|donnapop|dove|focus|fanpage|sky\\s*tg24|ansa|il\\s+post|corriere|" +
            "repubblica|il\\s+sole\\s+24\\s+ore|libero|virgilio|today|movieplayer|cinematografo|ecodelcinema|" +
            "sorrisi|dilei|donna|alfemminile|nostrofiglio|paginemovie|il\\s+fatto\\s+quotidiano|open|linkiesta|" +
            "agi|adnkronos|rainews|mediaset|la7|tv2000|tripadvisor|booking|airbnb|lonelyplanet"

    private val LEADING_SOURCE_REGEX = Regex(
        """^(?:(?:[-–—•|:]+\s*)?)(?:$SOURCE_NAMES)\b\s*[-–—•|:.]*\s*""",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_SEPARATORS_REGEX = Regex("""^[-–—•|:.,;]+\s*""")

    /**
     * Pulisce lo snippet web per salvarlo su una sola riga (max [maxLength]
     * caratteri): rimuove prefissi di fonte tipo "- Wikipedia" e ripetizioni del
     * titolo all'inizio, compatta gli spazi e tronca con ellissi.
     */
    fun cleanSnippet(title: String, snippet: String, maxLength: Int = 110): String {
        var text = snippet.replace(Regex("""\s+"""), " ").trim()
        val cleanTitle = title.replace(Regex("""\s+"""), " ").trim()
        if (text.isEmpty()) return ""
        repeat(3) {
            text = text.replace(LEADING_SEPARATORS_REGEX, "").trim()
            if (cleanTitle.isNotEmpty() && text.startsWith(cleanTitle, ignoreCase = true)) {
                text = text.substring(cleanTitle.length)
                    .replace(LEADING_SEPARATORS_REGEX, "")
                    .trim()
                return@repeat
            }
            val withoutSource = text.replaceFirst(LEADING_SOURCE_REGEX, "").trim()
            if (withoutSource == text) return@repeat
            text = withoutSource
        }
        text = text.replace(Regex("""\s+"""), " ").trim()
        if (text.isEmpty()) return ""
        if (maxLength <= 1) return text.take(maxLength.coerceAtLeast(0))
        return if (text.length <= maxLength) {
            text
        } else {
            text.take(maxLength - 1).trimEnd() + "…"
        }
    }

    private fun httpGet(url: String, userAgent: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 6000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "text/html,application/xhtml+xml")
                setRequestProperty("Accept-Language", "it-IT,it;q=0.9,en;q=0.6")
            }
            val code = connection.responseCode
            if (code !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                // Limita la dimensione per non caricare pagine enormi in memoria.
                val buffer = CharArray(8192)
                val out = StringBuilder()
                while (out.length < 300_000) {
                    val read = reader.read(buffer)
                    if (read <= 0) break
                    out.append(buffer, 0, read)
                }
                out.toString()
            }
        } catch (e: Exception) {
            Timber.d(e, "WebSearchClient: richiesta fallita")
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    // -----------------------------------------------------------------------
    // Parser HTML (puri, testabili su JVM)
    // -----------------------------------------------------------------------

    private val RESULT_LINK_REGEX = Regex(
        """<a\b[^>]*href="/url\?q=([^"&]+)[^"]*"[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val SNIPPET_BLOCK_REGEX = Regex(
        """<(?:div|span)[^>]*class="[^"]*(?:VwiC3b|IsZvec|st)[^"]*"[^>]*>(.*?)</(?:div|span)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    /**
     * Parser best-effort della pagina HTML essenziale di Google.
     * Restituisce lista vuota se la pagina è un interstitial JS o un CAPTCHA.
     */
    internal fun parseGoogleHtml(html: String, maxResults: Int): List<WebSearchResult> {
        if (html.contains("enablejs", ignoreCase = true) && !html.contains("/url?q=")) {
            return emptyList()
        }
        val snippets = SNIPPET_BLOCK_REGEX.findAll(html)
            .map { cleanHtml(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toList()
        val results = mutableListOf<WebSearchResult>()
        var snippetIndex = 0
        for (match in RESULT_LINK_REGEX.findAll(html)) {
            val title = cleanHtml(match.groupValues[2])
            if (title.isBlank()) continue
            val snippet = snippets.getOrNull(snippetIndex).orEmpty()
            snippetIndex++
            results.add(WebSearchResult(title = title, snippet = snippet))
            if (results.size >= maxResults) break
        }
        return results
    }

    private val DDG_TITLE_REGEX = Regex(
        """<a\b[^>]*result__a[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val DDG_SNIPPET_REGEX = Regex(
        """<(?:a|div)\b[^>]*result__snippet[^>]*>(.*?)</(?:a|div)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    /** Parser della versione HTML senza JavaScript di DuckDuckGo. */
    internal fun parseDuckDuckGoHtml(html: String, maxResults: Int): List<WebSearchResult> {
        val titles = DDG_TITLE_REGEX.findAll(html)
            .map { cleanHtml(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toList()
        if (titles.isEmpty()) return emptyList()
        val snippets = DDG_SNIPPET_REGEX.findAll(html)
            .map { cleanHtml(it.groupValues[1]) }
            .toList()
        return titles.take(maxResults).mapIndexed { index, title ->
            WebSearchResult(
                title = title,
                snippet = snippets.getOrNull(index).orEmpty()
            )
        }
    }

    private val BING_TITLE_REGEX = Regex(
        """<h2\b[^>]*>(.*?)</h2>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val BING_SNIPPET_REGEX = Regex(
        """<p\b[^>]*>(.*?)</p>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    /** Parser dei risultati organici di Bing (`li.b_algo`). */
    internal fun parseBingHtml(html: String, maxResults: Int): List<WebSearchResult> {
        if (!html.contains("b_algo")) return emptyList()
        val blocks = html.split("class=\"b_algo")
            .drop(1)
            .take(maxResults)
        val results = mutableListOf<WebSearchResult>()
        for (block in blocks) {
            val title = BING_TITLE_REGEX.find(block)
                ?.let { cleanHtml(it.groupValues[1]) }
                .orEmpty()
            if (title.isBlank()) continue
            val snippet = BING_SNIPPET_REGEX.find(block)
                ?.let { cleanHtml(it.groupValues[1]) }
                .orEmpty()
                .takeIf { it.length > 4 && !it.equals(title, ignoreCase = true) }
                .orEmpty()
            results.add(WebSearchResult(title = title, snippet = snippet))
        }
        return results
    }

    /** Rimuove tag HTML, decodifica entità comuni e compatta gli spazi. */
    internal fun cleanHtml(raw: String): String {
        val withoutTags = raw.replace(Regex("""<[^>]+>"""), " ")
        val decoded = decodeHtmlEntities(withoutTags)
        return decoded.replace(Regex("""\s+"""), " ").trim()
    }

    /** Decodifica entità HTML numeriche e nominali più comuni. */
    internal fun decodeHtmlEntities(input: String): String {
        var text = input
        text = text.replace(Regex("""&#x([0-9a-fA-F]+);""")) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && Character.isValidCodePoint(code)) {
                String(Character.toChars(code))
            } else {
                match.value
            }
        }
        text = text.replace(Regex("""&#(\d+);""")) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null && Character.isValidCodePoint(code)) {
                String(Character.toChars(code))
            } else {
                match.value
            }
        }
        val named = mapOf(
            "&amp;" to "&",
            "&quot;" to "\"",
            "&apos;" to "'",
            "&lt;" to "<",
            "&gt;" to ">",
            "&nbsp;" to " ",
            "&hellip;" to "…",
            "&mdash;" to "—",
            "&ndash;" to "–",
            "&laquo;" to "«",
            "&raquo;" to "»",
            "&lsquo;" to "‘",
            "&rsquo;" to "’",
            "&ldquo;" to "“",
            "&rdquo;" to "”",
            "&egrave;" to "è",
            "&eacute;" to "é",
            "&agrave;" to "à",
            "&igrave;" to "ì",
            "&ograve;" to "ò",
            "&ugrave;" to "ù",
            "&ccedil;" to "ç",
            "&deg;" to "°",
            "&euro;" to "€"
        )
        for ((entity, replacement) in named) {
            text = text.replace(entity, replacement, ignoreCase = true)
        }
        return text
    }
}
