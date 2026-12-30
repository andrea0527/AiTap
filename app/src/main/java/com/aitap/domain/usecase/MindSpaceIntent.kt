package com.aitap.domain.usecase

import com.aitap.ai.model.StructuredKeyValueParser
import java.util.Locale

/** Azioni supportate dal mini-orchestratore del Mind Space. */
enum class MindSpaceAction(val wire: String) {
    SEARCH("search"),
    CREATE_COLLECTION("create_collection"),
    GROUP_BY_TOPIC("group_by_topic"),
    MERGE_INTO_LIST("merge_into_list"),
    ENRICH_WEB("enrich_web"),
    COMPOSE_ANSWER("compose_answer")
}

/** Intento strutturato tradotto dal linguaggio naturale tramite CHIAVE: valore. */
data class MindSpaceIntent(
    val action: MindSpaceAction,
    val target: String? = null,
    val filter: String? = null,
    val extra: String? = null
)

/**
 * Prompt e parser tolleranti del mini-orchestratore AI del Mind Space.
 * Nessun agente libero: l'AI traduce solo la richiesta in 4 righe
 * (`ACTION/TARGET/FILTER/EXTRA`), tutte le modifiche al DB sono poi eseguite
 * in modo deterministico e annullabile in Kotlin.
 */
object MindSpaceIntentParser {

    private val PLACEHOLDER_TERMS = setOf(
        "null", "none", "n/a", "na", "n/d", "nessuno", "nessuna", "niente", "-", "--"
    )

    private val ATTRIBUTE_META_KEYS = setOf(
        "ACTION", "TARGET", "FILTER", "EXTRA", "ITEM", "COLLECTION", "TITLE", "TYPE",
        "SUMMARY", "LOOKUP", "CATEGORY", "TAGS", "START", "END", "DUE", "LOCATION"
    )

    private val TERM_KEYS = setOf("TERM", "TERMS", "KEYWORD", "KEYWORDS", "PAROLA", "PAROLE", "QUERY", "RICERCA", "TAG")

    private val REQUESTED_ATTR_LEADING_WORDS = listOf(
        "con", "il", "lo", "la", "i", "gli", "le", "un", "uno", "una",
        "del", "della", "dello", "dei", "degli", "delle", "di",
        "aggiungi", "aggiungimi", "metti", "mettimi", "estrai", "estraimi",
        "trova", "trovami", "dammi", "arricchisci", "arricchiscimi", "anche", "pure"
    )

    /** Costruisce il prompt CHIAVE: valore per tradurre la richiesta in intento. */
    fun buildPrompt(userText: String, existingCollections: List<String>): String {
        val cleanUser = userText.trim().replace("\"", "'").replace(Regex("""\s+"""), " ")
        return buildString {
            appendLine("Translate the user's request about their personal Mind Space into ONE structured intent.")
            appendLine("Reply ONLY with these four plain-text lines (no markdown, no JSON, no explanations):")
            appendLine("ACTION: search | create_collection | group_by_topic | merge_into_list | enrich_web | compose_answer")
            appendLine("TARGET: short collection/list name or search query")
            appendLine("FILTER: criteria/category to select existing items, or empty")
            appendLine("EXTRA: requested attributes (e.g. \"genere, anno\") or creative deliverable (e.g. \"pasti equilibrati\")")
            appendLine()
            appendLine("How to choose ACTION:")
            appendLine("- search: user only wants to find or see items; TARGET is the search query.")
            appendLine("- create_collection: user wants a new empty section/collection; TARGET is its short name.")
            appendLine("- group_by_topic: user wants to gather existing items into one collection; TARGET is a short clean collection name.")
            appendLine("- merge_into_list: user wants to merge matching items or collections into one list/collection, optionally adding attributes; EXTRA lists the attributes.")
            appendLine("- enrich_web: user wants to add/look up data (e.g. genre, year) for existing items; TARGET/FILTER select items, EXTRA lists the attributes.")
            appendLine("- compose_answer: user wants a new composed result or plan from existing items; FILTER selects the source items, EXTRA is the deliverable.")
            if (existingCollections.isNotEmpty()) {
                appendLine("Existing collections: ${existingCollections.take(20).joinToString(", ")}")
            }
            appendLine()
            appendLine("Examples:")
            appendLine("User: \"cerca project hail mary\"")
            appendLine("ACTION: search")
            appendLine("TARGET: project hail mary")
            appendLine("FILTER:")
            appendLine("EXTRA:")
            appendLine("---")
            appendLine("User: \"raggruppa le ricette\"")
            appendLine("ACTION: group_by_topic")
            appendLine("TARGET: Ricette")
            appendLine("FILTER: ricette")
            appendLine("EXTRA:")
            appendLine("---")
            appendLine("User: \"unisci tutti i film in un elenco con il genere\"")
            appendLine("ACTION: merge_into_list")
            appendLine("TARGET: Film")
            appendLine("FILTER: film")
            appendLine("EXTRA: genere")
            appendLine("---")
            appendLine("User: \"metti il genere ai film\"")
            appendLine("ACTION: enrich_web")
            appendLine("TARGET: Film")
            appendLine("FILTER: film")
            appendLine("EXTRA: genere")
            appendLine("---")
            appendLine("User: \"combinami le ricette in pasti equilibrati\"")
            appendLine("ACTION: compose_answer")
            appendLine("TARGET: Ricette")
            appendLine("FILTER: ricette")
            appendLine("EXTRA: pasti equilibrati")
            appendLine()
            appendLine("User: \"$cleanUser\"")
            append("ACTION:")
        }.trimEnd()
    }

    /** Interpreta la risposta del modello (CHIAVE: valore, con fallback JSON). */
    fun parse(rawText: String): MindSpaceIntent? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null
        var fields = StructuredKeyValueParser.parseFields(trimmed)
        if (fields["ACTION"].isNullOrBlank()) {
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start >= 0 && end > start) {
                fields = StructuredKeyValueParser.parseFields(trimmed.substring(start, end + 1))
            }
        }
        var actionRaw = StructuredKeyValueParser.cleanValue(fields["ACTION"])
        if (actionRaw == null) {
            // Modello che risponde con la sola parola chiave dell'azione.
            actionRaw = trimmed.lineSequence()
                .map { it.trim().trim('"', '\'', '.', ':', '`', ' ') }
                .filter { it.isNotEmpty() }
                .take(3)
                .firstOrNull { mapAction(it) != null }
        }
        val action = actionRaw?.let { mapAction(it) } ?: return null
        return MindSpaceIntent(
            action = action,
            target = StructuredKeyValueParser.cleanValue(fields["TARGET"]),
            filter = StructuredKeyValueParser.cleanValue(fields["FILTER"]),
            extra = StructuredKeyValueParser.cleanValue(fields["EXTRA"])
        )
    }

    private fun mapAction(raw: String): MindSpaceAction? {
        val key = raw.trim().lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z]+"""), "_")
            .trim('_')
        if (key.isEmpty()) return null
        return when {
            key in setOf("search", "cerca", "ricerca", "find", "lookup") -> MindSpaceAction.SEARCH
            key in setOf(
                "create_collection", "createcollection", "crea_collection", "crea_raccolta",
                "new_collection", "nuova_raccolta", "crea_sezione"
            ) -> MindSpaceAction.CREATE_COLLECTION
            key in setOf(
                "group_by_topic", "groupbytopic", "group", "group_by", "raggruppa", "raggruppamento"
            ) -> MindSpaceAction.GROUP_BY_TOPIC
            key in setOf(
                "merge_into_list", "mergeintolist", "merge", "merge_list", "unisci", "unione", "unire"
            ) -> MindSpaceAction.MERGE_INTO_LIST
            key in setOf("enrich_web", "enrichweb", "enrich", "arricchisci", "arricchimento", "web") ->
                MindSpaceAction.ENRICH_WEB
            key in setOf(
                "compose_answer", "composeanswer", "compose", "componi", "risposta", "composizione"
            ) -> MindSpaceAction.COMPOSE_ANSWER
            key.contains("enrich") || key.contains("arricch") || key.contains("web") -> MindSpaceAction.ENRICH_WEB
            key.contains("merge") || key.contains("unisci") || key.contains("unire") -> MindSpaceAction.MERGE_INTO_LIST
            key.contains("group") || key.contains("raggrupp") -> MindSpaceAction.GROUP_BY_TOPIC
            key.contains("compose") || key.contains("componi") -> MindSpaceAction.COMPOSE_ANSWER
            key.contains("create") || key.contains("crea") -> MindSpaceAction.CREATE_COLLECTION
            key.contains("search") || key.contains("cerc") || key.contains("trova") -> MindSpaceAction.SEARCH
            else -> null
        }
    }

    /**
     * Estrae dal testo gli attributi richiesti (es. "genere, anno") in forma
     * pulita. Usato per l'arricchimento web e per i prompt di merge.
     */
    fun parseRequestedAttributes(extra: String): List<String> {
        if (extra.isBlank()) return emptyList()
        val parts = extra.split(Regex("""[,;/|]|\s+e\s+|\s+ed\s+""", RegexOption.IGNORE_CASE))
        return parts.map { normalizeRequestedAttribute(it) }
            .filter { it.isNotBlank() && it.length in 2..30 && it !in PLACEHOLDER_TERMS }
            .distinct()
            .take(6)
    }

    private fun normalizeRequestedAttribute(raw: String): String {
        var value = raw.trim().lowercase(Locale.ITALIAN)
            .trim('"', '\'', ':', '.', ',', ';', '(', ')')
            .replace(Regex("""\s+"""), " ")
            .trim()
        var changed = true
        while (changed && value.isNotEmpty()) {
            changed = false
            if (value.startsWith("l'") || value.startsWith("l’")) {
                value = value.substring(2).trim()
                changed = true
                continue
            }
            for (word in REQUESTED_ATTR_LEADING_WORDS) {
                if (value.startsWith("$word ")) {
                    value = value.removePrefix("$word ").trim()
                    changed = true
                    break
                }
            }
        }
        return value.replace(Regex("""[\s\-]+"""), "_").trim('_')
    }

    /**
     * Estrae le coppie attributo/valore dalla risposta del modello, mappandole
     * sulle chiavi richieste (case-insensitive) e scartando i placeholder.
     */
    fun parseAttributeValues(rawText: String, requestedKeys: List<String>): Map<String, String> {
        val text = rawText.trim()
        if (text.isEmpty()) return emptyMap()
        val normalizedRequested = requestedKeys
            .map { normalizeRequestedAttribute(it) }
            .filter { it.isNotBlank() }
            .distinct()

        // Alcuni modelli scrivono più coppie sulla stessa riga: "GENERE: Horror, ANNO: 2009".
        val expanded = text.replace(
            Regex("""([,;])\s*(?=[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ _-]{1,24}\s*:)"""),
            "\n"
        )
        val blocks = StructuredKeyValueParser.parseBlocks(expanded)
        val result = LinkedHashMap<String, String>()

        for (block in blocks) {
            for ((rawKey, rawValue) in block.entries) {
                if (rawKey in ATTRIBUTE_META_KEYS) continue
                val value = StructuredKeyValueParser.cleanValue(rawValue) ?: continue
                val normalizedKey = normalizeRequestedAttribute(rawKey)
                if (normalizedKey.isBlank()) continue
                val matched = normalizedRequested.firstOrNull { req ->
                    normalizedKey == req ||
                        normalizedKey.startsWith(req) ||
                        req.startsWith(normalizedKey) ||
                        normalizedKey.contains(req)
                }
                val fallbackForRequested = if (matched == null) {
                    normalizedRequested.firstOrNull { it !in result }
                } else null
                val finalKey = matched ?: fallbackForRequested ?: normalizedKey
                if (finalKey.isNotBlank() && finalKey !in result) {
                    result[finalKey] = value.take(80)
                }
            }
        }

        if (result.isEmpty()) {
            for (key in normalizedRequested) {
                val pattern = Regex("""(?i)(?:^|[^\p{L}])${Regex.escape(key)}[^\p{L}\d]*[:\-]?\s*([^\n,;]+)""")
                val found = pattern.find(text)?.groupValues?.getOrNull(1)
                val clean = StructuredKeyValueParser.cleanValue(found)
                if (clean != null) result[key] = clean.take(80)
            }
        }
        if (result.isEmpty() && normalizedRequested.size == 1) {
            val firstLine = text.lineSequence()
                .map { it.trim().replaceFirst(Regex("""^(?:[-*•]|\d+[.)])\s+"""), "") }
                .firstOrNull { it.isNotBlank() }
            val clean = StructuredKeyValueParser.cleanValue(firstLine)
            if (clean != null && !clean.contains(':')) {
                result[normalizedRequested.first()] = clean.take(80)
            }
        }
        return result
    }

    /** Estrae i termini/sinonimi per l'espansione semantica della ricerca. */
    fun parseExpandedTerms(rawText: String): List<String> {
        val raw = rawText.trim()
        if (raw.isEmpty()) return emptyList()
        val fromKeyedLines = raw.lines().mapNotNull { line ->
            val clean = line.trim().trim('\uFEFF')
            if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith("```")) return@mapNotNull null
            val noBullet = clean.replaceFirst(Regex("""^(?:[-*•]|\d+[.)])\s+"""), "")
                .replace("**", "").trim()
            val colon = noBullet.indexOf(':')
            if (colon <= 0) return@mapNotNull null
            val key = noBullet.substring(0, colon).trim().uppercase(Locale.ROOT)
            if (key !in TERM_KEYS) return@mapNotNull null
            noBullet.substring(colon + 1).trim()
        }
        val fallbackLines = if (fromKeyedLines.isEmpty()) {
            raw.lines().map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("```") }
                .map { it.replaceFirst(Regex("""^(?:[-*•]|\d+[.)])\s+"""), "") }
        } else emptyList()

        val candidates = (fromKeyedLines + fallbackLines).flatMap { it.split(',', ';', '|') }
        return candidates.mapNotNull { rawTerm ->
            val term = rawTerm.trim()
                .trim('"', '\'', '#', '.', ':', '-', ' ')
                .lowercase(Locale.ITALIAN)
                .take(40)
            term.takeIf { it.length in 2..40 && it !in PLACEHOLDER_TERMS }
        }.distinct().take(8)
    }

    /**
     * Interpreta le assegnazioni del worker di raggruppamento:
     * blocchi con `ITEM: n` e `COLLECTION: nome`, separati da `---`.
     * Restituisce coppie (indice 0-based nell'array del batch, nome raccolta).
     */
    fun parseGroupingAssignments(rawText: String, batchSize: Int): List<Pair<Int, String>> {
        if (batchSize <= 0) return emptyList()
        val blocks = StructuredKeyValueParser.parseBlocks(rawText)
        val out = mutableListOf<Pair<Int, String>>()
        var autoIndex = 0
        for (block in blocks) {
            val itemRaw = StructuredKeyValueParser.cleanValue(
                block["ITEM"] ?: block["ELEMENT"] ?: block["INDEX"] ?: block["ID"] ?: block["NUMERO"]
            )
            val parsedNumber = itemRaw?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() }
            val index = when {
                parsedNumber == null -> autoIndex.takeIf { it < batchSize }
                parsedNumber in 1..batchSize -> parsedNumber - 1
                parsedNumber in 0 until batchSize -> parsedNumber
                else -> null
            }
            val name = MindSpaceHeuristics.cleanCollectionName(
                block["COLLECTION"] ?: block["RACCOLTA"] ?: block["LIST"] ?: block["LISTA"] ?:
                    block["TARGET"] ?: block["CATEGORY"] ?: block["CATEGORIA"] ?: block["TEMA"]
            )
            if (index != null && name != null) out.add(index to name)
            autoIndex++
        }
        if (out.isEmpty()) {
            // Fallback: righe "1: Film" oppure "1. Film"
            for (line in rawText.lines()) {
                val match = Regex("""^\s*(\d+)\s*[:.)-]\s*(.+)$""").matchEntire(line)
                if (match != null) {
                    val number = match.groupValues[1].toIntOrNull() ?: continue
                    val index = if (number in 1..batchSize) number - 1 else if (number in 0 until batchSize) number else continue
                    val name = MindSpaceHeuristics.cleanCollectionName(match.groupValues[2]) ?: continue
                    out.add(index to name)
                }
            }
        }
        return out.distinctBy { it.first }
    }

    /**
     * Fallback deterministico (grammaticale, senza parole chiave di dominio) usato
     * solo se il motore AI non risponde o restituisce un intento non valido.
     * Permette ai comandi più comuni di funzionare anche offline.
     */
    fun localFallbackIntent(text: String): MindSpaceIntent? {
        val clean = text.trim().trimEnd('.', '!', '?')
        if (clean.isBlank()) return null

        val mergeRegex = Regex(
            """^(?:unisci|uniscimi|unire|accorpa)\s+(.+?)\s+in\s+(?:un\s+|una\s+)?(?:elenco|lista|raccolta)(?:\s+(?:con|per|di)\s+(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        mergeRegex.matchEntire(clean)?.let { match ->
            val subject = MindSpaceHeuristics.stripLeadingArticles(match.groupValues[1])
            val extraRaw = match.groupValues[2].trim()
            val attrs = parseRequestedAttributes(extraRaw)
            return MindSpaceIntent(
                action = MindSpaceAction.MERGE_INTO_LIST,
                target = MindSpaceHeuristics.cleanCollectionName(subject) ?: "Elenco",
                filter = subject.ifBlank { null },
                extra = if (attrs.isNotEmpty()) attrs.joinToString(", ") else extraRaw.takeIf { it.isNotBlank() }
            )
        }

        val composeRegex = Regex(
            """^(?:combina|combinami|componi|componimi|prepara|preparami|genera|generami|suggerisci|suggeriscimi)\s+(.+?)\s+in\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )
        composeRegex.matchEntire(clean)?.let { match ->
            val subject = MindSpaceHeuristics.stripLeadingArticles(match.groupValues[1])
            return MindSpaceIntent(
                action = MindSpaceAction.COMPOSE_ANSWER,
                target = subject.ifBlank { null },
                filter = subject.ifBlank { null },
                extra = match.groupValues[2].trim()
            )
        }

        val groupRegex = Regex(
            """^(?:raggruppa|raggruppami|raggruppare)\s+(.+?)(?:\s+in\s+(?:una\s+|un\s+)?(?:raccolta|collezione|elenco|lista))?$""",
            RegexOption.IGNORE_CASE
        )
        groupRegex.matchEntire(clean)?.let { match ->
            val subjectRaw = match.groupValues[1].trim()
            val subject = MindSpaceHeuristics.stripLeadingArticles(subjectRaw)
            if (subject.isBlank() || subject.lowercase(Locale.ITALIAN) in setOf("tutto", "tutti", "tutte")) {
                return MindSpaceIntent(MindSpaceAction.GROUP_BY_TOPIC)
            }
            return MindSpaceIntent(
                action = MindSpaceAction.GROUP_BY_TOPIC,
                target = MindSpaceHeuristics.cleanCollectionName(subject),
                filter = subject
            )
        }

        val enrichRegex = Regex(
            """^(?:metti|mettimi|aggiungi|aggiungimi|arricchisci|arricchiscimi|estrai|estraimi)\s+(.+?)\s+(?:a|ai|agli|alle|al|alla|allo|su|per)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )
        enrichRegex.matchEntire(clean)?.let { match ->
            val attrsRaw = match.groupValues[1].trim()
            val subject = MindSpaceHeuristics.stripLeadingArticles(match.groupValues[2])
            val attrs = parseRequestedAttributes(attrsRaw).joinToString(", ").ifBlank { attrsRaw }
            return MindSpaceIntent(
                action = MindSpaceAction.ENRICH_WEB,
                target = MindSpaceHeuristics.cleanCollectionName(subject),
                filter = subject,
                extra = attrs
            )
        }

        val createRegex = Regex(
            """^(?:crea|creami|creare|aggiungi|aggiungimi)\s+(?:una\s+|un\s+)?(?:nuova\s+)?(?:raccolta|collezione|sezione|cartella)\s+(?:chiamata\s+|denominata\s+|dal\s+nome\s+)?(.+)$""",
            RegexOption.IGNORE_CASE
        )
        createRegex.matchEntire(clean)?.let { match ->
            val raw = match.groupValues[1].trim()
            if (raw.startsWith("con ", true) || raw.startsWith("di ", true) || raw.startsWith("per ", true)) {
                val subject = MindSpaceHeuristics.stripLeadingArticles(
                    raw.replaceFirst(Regex("""^(?:con|di|per)\s+""", RegexOption.IGNORE_CASE), "")
                )
                return MindSpaceIntent(
                    action = MindSpaceAction.GROUP_BY_TOPIC,
                    target = MindSpaceHeuristics.cleanCollectionName(subject),
                    filter = subject.ifBlank { null }
                )
            }
            return MindSpaceIntent(
                action = MindSpaceAction.CREATE_COLLECTION,
                target = MindSpaceHeuristics.cleanCollectionName(raw)
            )
        }

        val searchPrefix = Regex("""^(?:cerca|cercami|trova|trovami)\s+(.+)$""", RegexOption.IGNORE_CASE)
        searchPrefix.matchEntire(clean)?.let { match ->
            val query = match.groupValues[1].trim()
            if (query.isNotBlank()) {
                return MindSpaceIntent(MindSpaceAction.SEARCH, target = query)
            }
        }
        return null
    }
}

/** Utility di normalizzazione per nomi raccolta, icone e testi. */
object MindSpaceHeuristics {

    private val LEADING_ARTICLE_REGEX = Regex(
        """^(?:tutti\s+i|tutte\s+le|tutti\s+gli|tutte|tutti|tutto|tutta|gli|le|i|il|lo|la|un|uno|una|dei|degli|delle|del|della|dello|di)\s+""",
        RegexOption.IGNORE_CASE
    )

    fun stripLeadingArticles(raw: String): String {
        var value = raw.trim()
        var changed = true
        while (changed) {
            val next = value.replaceFirst(LEADING_ARTICLE_REGEX, "").trim()
            changed = next != value
            value = next
        }
        if (value.startsWith("l'", ignoreCase = true) || value.startsWith("l’", ignoreCase = true)) {
            value = value.substring(2).trim()
        }
        return value
    }

    fun capitalize(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) return value
        return value.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ITALIAN) else it.toString() }
    }

    /** Nome raccolta breve e pulito a partire da un testo grezzo. */
    fun cleanCollectionName(raw: String?): String? {
        if (raw == null) return null
        var value = StructuredKeyValueParser.cleanValue(raw) ?: return null
        value = value.replace(Regex("""\s+"""), " ").trim().trim('"', '\'', '.', ',', ';', ':')
        value = stripLeadingArticles(value)
        value = value.replace(
            Regex("""\s+(?:in|con|per|che)\s+.*$""", RegexOption.IGNORE_CASE),
            ""
        ).trim()
        value = value.take(40).trim()
        if (value.isBlank()) return null
        return capitalize(value)
    }

    /** Icona suggerita per una raccolta a partire dal nome (per la UI). */
    fun guessIconKey(name: String): String {
        val key = name.trim().lowercase(Locale.ITALIAN)
        return when {
            listOf("film", "cinema", "serie", "movie", "vod").any { key.contains(it) } -> "movie"
            listOf("ristorant", "ricett", "cucina", "cibo", "pasti", "pranzo", "cena").any { key.contains(it) } -> "restaurant"
            listOf("viagg", "volo", "vacanz", "hotel", "trasfer", "turism").any { key.contains(it) } -> "flight"
            listOf("lavoro", "ufficio", "progett", "riunion").any { key.contains(it) } -> "work"
            listOf("shopping", "acquist", "spesa", "prezz", "offert").any { key.contains(it) } -> "shopping"
            listOf("event", "appuntament", "calendari").any { key.contains(it) } -> "event"
            listOf("libri", "libro", "lettura", "romanzo").any { key.contains(it) } -> "book"
            listOf("salute", "sport", "palestra", "fitness", "allenament").any { key.contains(it) } -> "fitness"
            listOf("music", "canzon", "playlist").any { key.contains(it) } -> "music"
            listOf("scuol", "studio", "corso", "universit").any { key.contains(it) } -> "school"
            listOf("sold", "finanz", "bilancio", "bollett").any { key.contains(it) } -> "money"
            listOf("casa", "famiglia").any { key.contains(it) } -> "home"
            else -> "folder"
        }
    }
}
