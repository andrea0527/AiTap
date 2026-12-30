package com.aitap.ai.model

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import timber.log.Timber
import java.util.Locale

/**
 * Costruttore prompt condiviso e parser tolleranti.
 *
 * Per i modelli on-device (Gemini Nano, LiteRT-LM) il formato richiesto è un
 * testo compatto a righe `CHIAVE: valore`, con blocchi separati da `---`:
 * molto più stabile del JSON libero sui modelli piccoli. Il parser è
 * tollerante (maiuscole/minuscole, bullet, commenti, campi mancanti e risposte
 * troncate) e recupera i blocchi validi.
 *
 * Per BYOK (o quando la risposta inizia con `{`) resta attivo il formato JSON
 * con il relativo parser riparatore.
 *
 * Nessun filtro a parole chiave hardcodate: è interamente l'AI a comprendere il
 * contesto d'insieme, decidere cosa vale davvero la pena salvare e segnalare
 * (LOOKUP) se serve una verifica rapida sul web.
 */
object AiPromptBuilder {

    private val PLACEHOLDER_VALUES = setOf(
        "null", "none", "n/a", "na", "n/d", "nessuno", "nessuna", "vuoto", "-", "--", "—", "–"
    )

    private val KEY_VALUE_KEYS = setOf(
        "TYPE", "TITLE", "SUMMARY", "CATEGORY", "TAGS", "START", "END",
        "LOCATION", "DUE", "LEAD_MIN", "LOOKUP", "HIGHLIGHTS", "HIGHLIGHT",
        "NOTES", "NOTE", "REASON"
    )

    private val KEY_LINE_REGEX = Regex("""^([A-Za-z_][A-Za-z0-9_ \-]{0,24})\s*:\s*(.*)$""")
    private val BULLET_PREFIX_REGEX = Regex("""^(?:[-*•]\s*|\d+[.)]\s+)""")
    private val SEPARATOR_LINE_REGEX = Regex("""^[-_*=—–]{3,}$""")
    private val CONTINUATION_KEYS = setOf("SUMMARY", "NOTES", "NOTE", "REASON")

    /**
     * Step 1 (solo per modelli on-device compatti): lettura visiva fedele del
     * testo visibile nell'immagine, senza formato né interpretazione. Evita che il
     * modello si distragga dallo schema e allucini descrizioni generiche.
     */
    fun buildTranscribeInstruction(): String =
        "Copy verbatim all meaningful readable text visible in this image, top to bottom, preserving lines. Do NOT summarize, do NOT explain, do NOT add JSON, key-value labels or bullet points."

    /**
     * Step 2 (text-only dopo la trascrizione): ragionamento olistico sul testo
     * letto per capire l'intera scena e salvare solo ciò che conta davvero,
     * senza filtri o liste di parole hardcodate. Output in formato a righe.
     */
    fun buildReasoningFromTextInstruction(
        request: AiRequest,
        transcribedText: String,
        includeWebSearchRule: Boolean = false
    ): String {
        return """
Extract ONLY the genuinely useful items worth saving from the phone screen text below.
Output PLAIN TEXT in the exact KEY: value block format (no markdown, no JSON, no explanations).
Output language: ${request.languageCode}. Current date/time: ${request.currentDateTime} (${request.systemTimezone}).
App/context: ${request.prompt}

${keyValueFormat(includeWebSearchRule, request.languageCode)}

EXAMPLES:
${keyValueExamples(includeWebSearchRule)}

RULES:
${keyValueRules(includeWebSearchRule)}

TEXT FROM SCREEN:
$transcribedText

OUTPUT:
        """.trimIndent()
    }

    /**
     * Istruzione per estrazione multimodale in formato a righe (modelli on-device).
     */
    fun buildInstruction(
        request: AiRequest,
        includeWebSearchRule: Boolean = false
    ): String {
        return """
Extract ONLY the genuinely useful items worth saving from this screenshot.
Output PLAIN TEXT in the exact KEY: value block format (no markdown, no JSON, no explanations).
Output language: ${request.languageCode}. Current date/time: ${request.currentDateTime} (${request.systemTimezone}).
App/context: ${request.prompt}

${keyValueFormat(includeWebSearchRule, request.languageCode)}

EXAMPLES:
${keyValueExamples(includeWebSearchRule)}

RULES:
${keyValueRules(includeWebSearchRule)}

OUTPUT:
        """.trimIndent()
    }

    /**
     * Istruzione JSON usata da BYOK (provider cloud e server locali compatibili
     * OpenAI), dove il formato JSON strutturato resta il contratto preferito.
     */
    fun buildJsonInstruction(
        request: AiRequest,
        includeWebSearchRule: Boolean = false
    ): String {
        val lookupField = if (includeWebSearchRule) ",\"lookupQuery\":\"\"" else ""
        val lookupRule = if (includeWebSearchRule) {
            "\n- \"lookupQuery\": exact proper name/title from an item to verify on the web, or \"\" if none."
        } else {
            ""
        }
        return """
Extract ONLY the genuinely useful items worth saving from this screenshot as STRICT valid JSON (no markdown, close every [] and {}).
Output language: ${request.languageCode}. Current date/time: ${request.currentDateTime} (${request.systemTimezone}).
App: ${request.prompt}

Examples of good extraction:
- Q&A/comment thread asking for a name + reply giving "Project Hail Mary" -> 1 memory with title "Project Hail Mary" (ignore questions/reactions).
- Recipe post + readers asking substitutions -> 1 memory for the recipe itself.
- Two separate appointments -> 2 objects in "events".

JSON format:
{"memories":[{"title":"","summary":"","category":"Viaggi|Ricette|Lavoro|Eventi|Shopping|Personale|Note","tags":[]}],"events":[{"title":"","startIsoDateTime":"yyyy-MM-dd'T'HH:mm:ss","endIsoDateTime":null,"location":null,"notes":null}],"reminders":[{"actionRequired":true,"title":"","dueIsoDateTime":null,"remindBeforeMinutes":60,"reason":""}]$lookupField}

Rules:
- Read the full screen first. A thread about ONE subject produces ONE item whose "title" is the exact concrete name/answer — never a meta-label ("Reply to...", "Request for...", "Discussion about...").
- Multiple items ONLY for genuinely distinct subjects, events or tasks.$lookupRule
        """.trimIndent()
    }

    /**
     * Istruzione per richieste libere (non di estrazione strutturata), ad esempio
     * la descrizione di un ritaglio o l'interpretazione di un comando: il modello
     * risponde in testo semplice seguendo la richiesta dell'utente.
     */
    fun buildFreeformInstruction(request: AiRequest? = null): String {
        val language = request?.languageCode?.takeIf { it.isNotBlank() } ?: "it-IT"
        val dateLine = request?.let {
            "Current date/time: ${it.currentDateTime} (${it.systemTimezone})."
        }.orEmpty()
        val task = request?.prompt?.trim().orEmpty()
        return buildString {
            appendLine("Answer the user's request directly in plain text.")
            append("Output language: $language. ")
            if (dateLine.isNotBlank()) append(dateLine).append(' ')
            appendLine()
            appendLine("If the request explicitly asks for a specific format (for example JSON), follow it exactly.")
            appendLine("Do NOT wrap the answer in markdown fences or add generic preamble. Be concise and factual; do not invent details.")
            if (task.isNotBlank()) {
                appendLine()
                appendLine("REQUEST:")
                append(task)
            }
        }.trim()
    }

    private fun keyValueFormat(includeWebSearchRule: Boolean, languageCode: String): String =
        buildString {
            appendLine("OUTPUT FORMAT: plain text KEY: value lines. One block per item; separate blocks with a line containing only ---.")
            appendLine("TYPE: memory, event or reminder")
            appendLine("TITLE: short concrete title (exact name/answer, never a meta-label)")
            appendLine("SUMMARY: 1-2 short factual sentences in $languageCode")
            appendLine("CATEGORY: Viaggi, Ricette, Lavoro, Eventi, Shopping, Personale or Note")
            appendLine("TAGS: 2-4 short lowercase tags separated by commas")
            appendLine("START: event start, yyyy-MM-ddTHH:mm:ss (events only)")
            appendLine("END: event end, yyyy-MM-ddTHH:mm:ss or empty (events only)")
            appendLine("LOCATION: event location or empty (events only)")
            appendLine("DUE: reminder due, yyyy-MM-ddTHH:mm:ss or empty (reminders only)")
            appendLine("LEAD_MIN: reminder advance in minutes, integer or empty (reminders only)")
            if (includeWebSearchRule) {
                appendLine("LOOKUP: exact proper name/title from this block to verify on the web (e.g. Dune), or empty")
            }
        }.trimEnd()

    private fun keyValueExamples(includeWebSearchRule: Boolean): String {
        val lookupExample = if (includeWebSearchRule) "\nLOOKUP: Project Hail Mary" else ""
        return """
Example 1 - text: "What book is this? / Project Hail Mary / Looks cool thanks / Where to buy?"
TYPE: memory
TITLE: Project Hail Mary
SUMMARY: Libro di fantascienza citato nei commenti.
CATEGORY: Note
TAGS: libro, fantascienza$lookupExample

Example 2 - text: "Pasta al limone: 300g pasta, 1 lemon, butter. / Can I skip butter? / Looks delicious!"
TYPE: memory
TITLE: Pasta al limone
SUMMARY: Ricetta con 300g di pasta, 1 limone e burro.
CATEGORY: Ricette
TAGS: ricetta, pasta

Example 3 - text: "Dentist 2026-12-28 10:00 Via Roma 5. Pay electricity bill by 2026-12-31 18:00, remind me 1 hour before."
TYPE: event
TITLE: Dentista
SUMMARY: Visita dentistica.
START: 2026-12-28T10:00:00
END:
LOCATION: Via Roma 5
TAGS: salute
---
TYPE: reminder
TITLE: Pagare la bolletta
SUMMARY: Pagare la bolletta della luce entro fine anno.
DUE: 2026-12-31T18:00:00
LEAD_MIN: 60
TAGS: bolletta
        """.trimIndent()
    }

    private fun keyValueRules(includeWebSearchRule: Boolean): String = buildString {
        appendLine("- Read the ENTIRE screen/text first so you understand how lines relate.")
        appendLine("- A thread/Q&A/post about ONE subject produces ONE memory whose TITLE is the exact concrete name/answer — NEVER a meta-label (\"Reply to...\", \"Request for...\", \"Discussion about...\").")
        appendLine("- Ignore surrounding questions, reactions, opinions, headers, usernames, timestamps and UI labels.")
        appendLine("- Ground every value strictly in the text; do NOT invent facts.")
        appendLine("- Create multiple blocks (separated by ---) ONLY for genuinely distinct subjects, events or tasks.")
        appendLine("- Use TYPE memory for things worth remembering, event for appointments with a date/time, reminder when the user must do something.")
        appendLine("- Write every value on a single line; never use JSON, markdown fences or explanations.")
        if (includeWebSearchRule) {
            appendLine("- Use LOOKUP only for a concrete proper name/title visible in THIS block that deserves a quick web verification (movie, book, product, brand, place, acronym); otherwise leave it empty. Never write generic phrases or sentences.")
        }
    }.trimEnd()

    /** Prompt compatto usato dal pulsante "Riprova" nella notifica. */
    fun buildRetryContext(
        baseContext: String,
        userQuestion: String?,
        previousTitle: String? = null
    ): String {
        val cleanHint = userQuestion?.trim().orEmpty()
        val avoid = previousTitle?.trim()?.takeIf { it.isNotBlank() }
            ?.let { "\nDo NOT repeat \"$it\"." }
            .orEmpty()
        return if (cleanHint.isNotBlank()) {
            "$baseContext\nUser instruction: $cleanHint$avoid"
        } else {
            "$baseContext\nRetry: step back and understand the full context first, then keep ONLY the concrete core subject/answer/details the user cares about.$avoid"
        }
    }

    /** Prompt compatto usato per rigenerare un singolo elemento nella schermata di selezione. */
    fun buildRegenerateItemContext(
        baseContext: String,
        kindLabel: String,
        previousTitle: String,
        userHint: String?
    ): String {
        val extra = userHint?.trim()?.takeIf { it.isNotBlank() }?.let { "\nUser hint: $it" }.orEmpty()
        return "$baseContext\nImprove ONLY this $kindLabel item (previously \"$previousTitle\").$extra\nUse full screen context to return the exact concrete subject and details."
    }

    /** Parsing tollerante della risposta JSON di tutti i motori AI (senza filtri hardcodati). */
    fun parseResponse(rawText: String, engineName: String): AiResponse {
        val cleaned = extractJsonObject(rawText)
        val json = parseJsonLenient(cleaned)
        if (json == null) {
            Timber.w("%s: risposta JSON non valida anche dopo riparazione", engineName)
            return AiResponse(
                rawJson = rawText,
                success = false,
                error = "$engineName: risposta JSON non valida"
            )
        }

        val events = parseEvents(json)
        val reminders = parseReminders(json)
        val memories = parseMemories(json)
        val firstMem = memories.firstOrNull()

        val screenContext = json.stringOrNull("context") ?: json.stringOrNull("gist")
        val rawSummary = json.stringOrNull("summary") ?: firstMem?.summary ?: screenContext
        val rawHighlights = json.stringList("highlights").ifEmpty { firstMem?.highlights.orEmpty() }
        val rawTitle = json.stringOrNull("title") ?: firstMem?.title
        val rawKeyInfo = json.stringOrNull("extractedKeyInfo")
            ?: firstMem?.extractedKeyInfo
            ?: rawTitle
            ?: json.stringOrNull("keep")

        return AiResponse(
            rawJson = cleaned,
            parsedEvents = events,
            categorySuggested = json.stringOrNull("categorySuggested")
                ?: json.stringOrNull("category")
                ?: firstMem?.categorySuggested,
            tags = json.stringList("tags").ifEmpty { firstMem?.tags.orEmpty() },
            summary = rawSummary,
            highlights = rawHighlights,
            extractedKeyInfo = rawKeyInfo,
            detectedLinks = json.stringList("detectedLinks"),
            reminder = reminders.firstOrNull(),
            reminders = reminders,
            memories = memories,
            lookupQuery = json.stringOrNull("lookupQuery")?.takeIf { q ->
                val words = q.trim().split(Regex("\\s+"))
                words.size in 1..6 && !q.equals("null", ignoreCase = true)
            },
            success = true,
            error = null
        )
    }

    // -----------------------------------------------------------------------
    // Formato on-device: blocchi CHIAVE: valore separati da ---
    // -----------------------------------------------------------------------

    /** Risposta testuale libera (nessun formato strutturato) mappata in [AiResponse]. */
    fun parseFreeformResponse(rawText: String): AiResponse {
        val trimmed = rawText.trim()
        val clean = if (trimmed.startsWith("```") && trimmed.endsWith("```") && trimmed.length > 6) {
            trimmed.lines().drop(1).dropLast(1).joinToString("\n").trim()
        } else {
            trimmed
        }
        if (clean.isBlank()) {
            return AiResponse(rawJson = rawText, success = false, error = "Risposta vuota")
        }
        return AiResponse(rawJson = clean, summary = clean, success = true, error = null)
    }

    /**
     * Parser tollerante delle risposte a righe `CHIAVE: valore` prodotte dai
     * modelli on-device. Se il testo inizia con `{` delega al parser JSON.
     */
    fun parseKeyValueResponse(rawText: String, engineName: String = "AI"): AiResponse {
        val trimmed = rawText.trim()
        val afterFence = trimmed.removePrefix("```json").removePrefix("```").trim()
        if (trimmed.startsWith("{") || afterFence.startsWith("{")) {
            val json = parseResponse(rawText, engineName)
            if (json.success) return json
        }

        val blocks = extractKeyValueBlocks(rawText)
        val memories = mutableListOf<AiMemoryItem>()
        val events = mutableListOf<AiEvent>()
        val reminders = mutableListOf<AiReminder>()
        val tagsUnion = LinkedHashSet<String>()
        var firstCategory: String? = null
        var lookup: String? = null

        for (block in blocks) {
            val type = block["TYPE"].cleanField()?.lowercase(Locale.ROOT).orEmpty()
            val title = block["TITLE"].cleanField()
            val summary = block["SUMMARY"].cleanField()
                ?: block["NOTES"].cleanField()
                ?: block["REASON"].cleanField()
            val category = block["CATEGORY"].cleanField()
            val tags = parseTagsValue(block["TAGS"])
            val start = normalizeDateTime(block["START"])
            val end = normalizeDateTime(block["END"])
            val location = block["LOCATION"].cleanField()
            val due = normalizeDateTime(block["DUE"])
            val leadMinutes = parseLeadMinutes(block["LEAD_MIN"])
            val lookupValue = block["LOOKUP"].cleanField()
            val highlights = parseHighlightsValue(block["HIGHLIGHTS"] ?: block["HIGHLIGHT"])

            if (lookup == null && lookupValue != null) lookup = lookupValue
            tagsUnion.addAll(tags)
            if (firstCategory == null && category != null) firstCategory = category

            val isEvent = type.contains("event") || (type.isBlank() && start != null)
            val isReminder = type.contains("remind") || type.contains("task") ||
                type.contains("todo") || type.contains("scaden") ||
                (type.isBlank() && !isEvent && (due != null || leadMinutes != null))

            when {
                isEvent -> {
                    if (title != null && start != null) {
                        events.add(
                            AiEvent(
                                title = title,
                                startIsoDateTime = start,
                                endIsoDateTime = end,
                                location = location,
                                notes = summary,
                                confidence = 0.5f
                            )
                        )
                    }
                }
                isReminder -> {
                    if (title != null) {
                        reminders.add(
                            AiReminder(
                                actionRequired = true,
                                title = title,
                                dueIsoDateTime = due,
                                remindIsoDateTime = null,
                                remindBeforeMinutes = leadMinutes,
                                reason = summary,
                                confidence = 0.5f
                            )
                        )
                    }
                }
                else -> {
                    val memoryTitle = title ?: summary?.take(70)
                    if (!memoryTitle.isNullOrBlank()) {
                        memories.add(
                            AiMemoryItem(
                                title = memoryTitle,
                                summary = summary,
                                highlights = highlights,
                                categorySuggested = category,
                                tags = tags,
                                extractedKeyInfo = memoryTitle
                            )
                        )
                    }
                }
            }
        }

        if (memories.isEmpty() && events.isEmpty() && reminders.isEmpty()) {
            if (afterFence.startsWith("{") || trimmed.contains("{")) {
                val json = parseResponse(rawText, engineName)
                if (json.success) return json
            }
            Timber.w("%s: risposta key-value senza blocchi validi", engineName)
            return AiResponse(
                rawJson = rawText,
                success = false,
                error = "$engineName: risposta non valida"
            )
        }

        val firstMem = memories.firstOrNull()
        val firstEvent = events.firstOrNull()
        val firstReminder = reminders.firstOrNull()
        val fallbackTitle = firstMem?.title ?: firstEvent?.title ?: firstReminder?.title
        val fallbackSummary = firstMem?.summary ?: firstEvent?.notes ?: firstReminder?.reason
        val fallbackTags = firstMem?.tags?.takeIf { it.isNotEmpty() } ?: tagsUnion.toList()
        val fallbackCategory = firstMem?.categorySuggested ?: firstCategory
        val fallbackHighlights = firstMem?.highlights.orEmpty()

        return AiResponse(
            rawJson = rawText.trim(),
            parsedEvents = events,
            categorySuggested = fallbackCategory,
            tags = fallbackTags,
            summary = fallbackSummary,
            highlights = fallbackHighlights,
            extractedKeyInfo = fallbackTitle,
            detectedLinks = emptyList(),
            reminder = firstReminder,
            reminders = reminders,
            memories = memories,
            lookupQuery = lookup,
            success = true,
            error = null
        )
    }

    /** Estrae i blocchi CHIAVE/valore tollerando commenti, bullet, maiuscole e risposte troncate. */
    private fun extractKeyValueBlocks(rawText: String): List<Map<String, String>> {
        val blocks = mutableListOf<Map<String, String>>()
        var current = LinkedHashMap<String, String>()
        var lastKey: String? = null

        fun flush() {
            if (current.isNotEmpty()) {
                blocks.add(current)
                current = LinkedHashMap()
            }
            lastKey = null
        }

        for (rawLine in rawText.lines()) {
            val line = rawLine.trim().trim('\uFEFF')
            if (line.isEmpty()) continue
            if (line.startsWith("```")) continue
            if (SEPARATOR_LINE_REGEX.matches(line)) {
                flush()
                continue
            }
            if (line.startsWith("#")) continue

            val withoutBullet = line.replaceFirst(BULLET_PREFIX_REGEX, "").trim()
            if (withoutBullet.isEmpty()) continue
            val cleanedLine = withoutBullet.replace("**", "").trim()
            val match = KEY_LINE_REGEX.matchEntire(cleanedLine)
            if (match != null) {
                val key = normalizeKey(match.groupValues[1])
                if (key in KEY_VALUE_KEYS) {
                    if ((key == "TYPE" || key == "TITLE") && current.containsKey(key)) {
                        flush()
                    }
                    current[key] = match.groupValues[2].trim()
                    lastKey = key
                    continue
                }
            }

            // Riga di continuazione (es. SUMMARY andata a capo) solo per campi testuali.
            val continuationKey = lastKey
            if (current.isNotEmpty() && continuationKey != null && continuationKey in CONTINUATION_KEYS) {
                val prev = current[continuationKey].orEmpty()
                current[continuationKey] = if (prev.isBlank()) cleanedLine else "$prev $cleanedLine"
            }
        }
        flush()
        return blocks
    }

    private fun normalizeKey(raw: String): String =
        raw.trim()
            .trimEnd(':')
            .trim()
            .uppercase(Locale.ROOT)
            .replace(Regex("[\\s\\-]+"), "_")

    private fun String?.cleanField(): String? {
        if (this == null) return null
        var value = trim()
        if (value.length >= 2 &&
            ((value.startsWith("\"") && value.endsWith("\"")) ||
                (value.startsWith("'") && value.endsWith("'")))
        ) {
            value = value.substring(1, value.length - 1).trim()
        }
        if (value.isBlank()) return null
        if (value.lowercase(Locale.ROOT) in PLACEHOLDER_VALUES) return null
        return value
    }

    private fun parseTagsValue(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val cleaned = raw.trim().removePrefix("[").removeSuffix("]")
        return cleaned.split(Regex("[,;|]"))
            .mapNotNull { part ->
                part.trim().trim('"', '\'').trim().trimStart('#').trim().cleanField()
            }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(8)
    }

    private fun parseHighlightsValue(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.trim().removePrefix("[").removeSuffix("]")
            .split(Regex("[;|]"))
            .mapNotNull { it.trim().trim('"', '\'').cleanField() }
            .distinct()
            .take(4)
    }

    private fun parseLeadMinutes(raw: String?): Int? {
        val value = raw.cleanField() ?: return null
        return Regex("""\d+""").find(value)?.value?.toIntOrNull()?.takeIf { it >= 0 }
    }

    private fun normalizeDateTime(raw: String?): String? {
        val value = raw.cleanField() ?: return null
        val s = value.trim('"', '\'')
        val match = Regex("""^(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2})(?::(\d{2}))?(.*)$""").matchEntire(s)
        return if (match != null) {
            val seconds = match.groupValues[3].ifBlank { "00" }
            val suffix = match.groupValues[4].trim()
            "${match.groupValues[1]}T${match.groupValues[2]}:$seconds$suffix"
        } else {
            s
        }
    }

    /**
     * Tenta il parsing standard; se fallisce per piccoli errori di parentesi/virgole
     * tipici dei modelli piccoli, ripara la sintassi JSON e ritenta.
     */
    private fun parseJsonLenient(cleaned: String): JsonObject? {
        runCatching { JsonParser.parseString(cleaned).asJsonObject }.getOrNull()?.let { return it }
        val repaired = repairCommonJsonGlitches(cleaned)
        return runCatching { JsonParser.parseString(repaired).asJsonObject }.getOrNull()
    }

    fun repairCommonJsonGlitches(input: String): String {
        var s = input.trim()
        val rootKeys = listOf(
            "context", "keep", "gist", "memories", "events", "reminders",
            "hasFutureEvents", "title", "summary", "highlights",
            "categorySuggested", "category", "tags", "detectedLinks",
            "extractedKeyInfo", "quote", "confidence", "lookupQuery"
        )
        val keyAlt = rootKeys.joinToString("|")
        s = Regex("""\}\s*,\s*"($keyAlt)"\s*:""").replace(s) { m ->
            val prefix = s.substring(0, m.range.first + 1)
            if (isInsideUnclosedArray(prefix)) {
                "}],\"${m.groupValues[1]}\":"
            } else {
                m.value
            }
        }
        s = Regex("""\}\s*\]\s*\}\s*,\s*"($keyAlt)"\s*:""").replace(s) { m ->
            val prefix = s.substring(0, m.range.first + 1)
            if (isInsideUnclosedArray(prefix)) {
                "}],\"${m.groupValues[1]}\":"
            } else {
                m.value
            }
        }
        s = Regex(""",\s*([}\]])""").replace(s, "$1")
        s = balanceBrackets(s)
        return s
    }

    private fun isInsideUnclosedArray(prefix: String): Boolean {
        val stack = ArrayDeque<Char>()
        var inString = false
        var escaped = false
        for (ch in prefix) {
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (inString) continue
            when (ch) {
                '{', '[' -> stack.addLast(ch)
                '}' -> if (stack.lastOrNull() == '{') stack.removeLast()
                ']' -> if (stack.lastOrNull() == '[') stack.removeLast()
            }
        }
        return stack.lastOrNull() == '['
    }

    private fun balanceBrackets(input: String): String {
        val stack = ArrayDeque<Char>()
        val out = StringBuilder(input.length + 8)
        var inString = false
        var escaped = false
        for (ch in input) {
            if (escaped) {
                escaped = false
                out.append(ch)
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                out.append(ch)
                continue
            }
            if (ch == '"') {
                inString = !inString
                out.append(ch)
                continue
            }
            if (inString) {
                out.append(ch)
                continue
            }
            when (ch) {
                '{', '[' -> {
                    stack.addLast(ch)
                    out.append(ch)
                }
                '}' -> {
                    while (stack.lastOrNull() == '[') {
                        stack.removeLast()
                        out.append(']')
                    }
                    if (stack.lastOrNull() == '{') {
                        stack.removeLast()
                        out.append('}')
                    }
                }
                ']' -> {
                    while (stack.lastOrNull() == '{') {
                        stack.removeLast()
                        out.append('}')
                    }
                    if (stack.lastOrNull() == '[') {
                        stack.removeLast()
                        out.append(']')
                    }
                }
                else -> out.append(ch)
            }
        }
        if (inString) out.append('"')
        while (stack.isNotEmpty()) {
            val open = stack.removeLast()
            out.append(if (open == '{') '}' else ']')
        }
        return out.toString()
    }

    fun extractJsonObject(rawText: String): String {
        val withoutFences = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = withoutFences.indexOf('{')
        val end = withoutFences.lastIndexOf('}')
        return if (start >= 0 && end > start) {
            withoutFences.substring(start, end + 1)
        } else {
            withoutFences
        }
    }

    private fun parseEvents(json: JsonObject): List<AiEvent> {
        val result = mutableListOf<AiEvent>()
        val arr = json.get("events")?.takeIf { it.isJsonArray }?.asJsonArray ?: return result
        arr.forEach { element ->
            if (!element.isJsonObject) return@forEach
            val obj = element.asJsonObject
            val title = obj.stringOrNull("title") ?: return@forEach
            val start = obj.stringOrNull("startIsoDateTime") ?: return@forEach
            result.add(
                AiEvent(
                    title = title,
                    startIsoDateTime = start,
                    endIsoDateTime = obj.stringOrNull("endIsoDateTime"),
                    location = obj.stringOrNull("location"),
                    notes = obj.stringOrNull("notes"),
                    confidence = obj.get("confidence")
                        ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                        ?.let { runCatching { it.asFloat }.getOrNull() } ?: 0.5f
                )
            )
        }
        return result
    }

    private fun parseReminders(json: JsonObject): List<AiReminder> {
        val result = mutableListOf<AiReminder>()
        json.get("reminders")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { element ->
            if (!element.isJsonObject) return@forEach
            val parsed = parseAiReminder(element.asJsonObject)
            if (parsed != null && parsed.actionRequired && parsed.title.isNotBlank()) {
                result.add(parsed)
            }
        }
        json.get("reminder")?.takeIf { it.isJsonObject }?.asJsonObject?.let { obj ->
            val parsed = parseAiReminder(obj)
            if (parsed != null && parsed.actionRequired && parsed.title.isNotBlank() &&
                result.none { it.title.equals(parsed.title, ignoreCase = true) }
            ) {
                result.add(parsed)
            }
        }
        return result
    }

    private fun parseMemories(json: JsonObject): List<AiMemoryItem> {
        val result = mutableListOf<AiMemoryItem>()
        json.get("memories")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { element ->
            if (!element.isJsonObject) return@forEach
            val obj = element.asJsonObject
            val title = obj.stringOrNull("title") ?: return@forEach
            result.add(
                AiMemoryItem(
                    title = title,
                    summary = obj.stringOrNull("summary"),
                    highlights = obj.stringList("highlights"),
                    categorySuggested = obj.stringOrNull("categorySuggested") ?: obj.stringOrNull("category"),
                    tags = obj.stringList("tags"),
                    extractedKeyInfo = obj.stringOrNull("extractedKeyInfo") ?: title
                )
            )
        }
        return result
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        return get(key)
            ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
            ?.asString
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun JsonObject.stringList(key: String): List<String> {
        return get(key)
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?.mapNotNull { el ->
                el?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                    ?.asString
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }
            ?: emptyList()
    }
}
