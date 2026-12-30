package com.aitap.ai.model

import com.google.gson.JsonParser
import java.util.Locale

/**
 * Parser generico e tollerante di risposte testuali in formato `CHIAVE: valore`
 * (con eventuali blocchi separati da `---`). Usato dal mini-orchestratore del
 * Mind Space, dall'arricchimento web e dal raggruppamento in background.
 *
 * Gestisce:
 * - righe vuote, commenti `#`, fence markdown, bullet iniziali (`- `, `* `, `1. `);
 * - chiavi case-insensitive e con `**grassetto**` attorno;
 * - valori placeholder (`null`, `nessuno`, `-`, ...) trasformati in null;
 * - blocchi multipli separati da almeno tre trattini/underscore/asterischi;
 * - fallback JSON se la risposta è un oggetto JSON.
 */
object StructuredKeyValueParser {

    private val PLACEHOLDER_VALUES = setOf(
        "null", "none", "n/a", "na", "n/d", "nessuno", "nessuna", "vuoto", "vuota",
        "-", "--", "—", "–", "\"\"", "''"
    )

    private val KEY_REGEX = Regex("""^([A-Za-zÀ-ÿ_][A-Za-zÀ-ÿ0-9_ \-]{0,35})\s*:\s*(.*)$""")
    private val BULLET_REGEX = Regex("""^(?:[-*•]\s+|\d+[.)]\s+)""")
    private val SEPARATOR_REGEX = Regex("""^[-_*=—–]{3,}$""")
    private val CONTINUATION_KEYS = setOf("SUMMARY", "NOTES", "NOTE", "REASON")
    private val BLOCK_START_KEYS = setOf("TYPE", "TITLE", "ITEM", "ACTION")

    /** Estrae tutti i blocchi `CHIAVE: valore` presenti nel testo. */
    fun parseBlocks(rawText: String): List<Map<String, String>> {
        val trimmed = rawText.trim()
        if (trimmed.startsWith("{")) {
            fromJsonObject(trimmed)?.let { return listOf(it) }
        }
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
            if (line.startsWith("#")) continue
            if (SEPARATOR_REGEX.matches(line)) {
                flush()
                continue
            }

            val withoutBullet = line.replaceFirst(BULLET_REGEX, "").trim()
            if (withoutBullet.isEmpty()) continue
            val cleanedLine = withoutBullet.replace("**", "").trim()

            val match = KEY_REGEX.matchEntire(cleanedLine)
            if (match != null) {
                val key = normalizeKey(match.groupValues[1])
                if (key.isNotEmpty()) {
                    if (current.containsKey(key) && key in BLOCK_START_KEYS) flush()
                    current[key] = match.groupValues[2].trim()
                    lastKey = key
                    continue
                }
            }

            val continuationKey = lastKey
            if (current.isNotEmpty() && continuationKey != null && continuationKey in CONTINUATION_KEYS) {
                val previous = current[continuationKey].orEmpty()
                current[continuationKey] = if (previous.isBlank()) cleanedLine else "$previous $cleanedLine"
            }
        }
        flush()
        return blocks
    }

    /** Primo blocco di campi (oppure oggetto vuoto se non presente). */
    fun parseFields(rawText: String): Map<String, String> =
        parseBlocks(rawText).firstOrNull().orEmpty()

    fun normalizeKey(raw: String): String =
        raw.trim()
            .trimEnd(':')
            .trim()
            .uppercase(Locale.ROOT)
            .replace(Regex("""[\s\-]+"""), "_")
            .trim('_')

    /** Pulisce un valore: toglie virgolette di contorno e traduce i placeholder in null. */
    fun cleanValue(raw: String?): String? {
        if (raw == null) return null
        var value = raw.trim()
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

    private fun fromJsonObject(raw: String): Map<String, String>? {
        return try {
            val element = JsonParser.parseString(raw)
            if (!element.isJsonObject) return null
            val out = LinkedHashMap<String, String>()
            for ((k, v) in element.asJsonObject.entrySet()) {
                if (v.isJsonPrimitive) {
                    out[normalizeKey(k)] = v.asString
                } else if (v.isJsonArray) {
                    out[normalizeKey(k)] = v.asJsonArray.joinToString(", ") { it.asString }
                }
            }
            out.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }
}
