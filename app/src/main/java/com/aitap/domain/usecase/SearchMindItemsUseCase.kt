package com.aitap.domain.usecase

import com.aitap.ai.engine.AiEngine
import com.aitap.ai.model.AiRequest
import com.aitap.data.room.entities.MindItem
import com.aitap.domain.repository.MindItemRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import timber.log.Timber
import java.util.Locale

/**
 * Ricerca ibrida del Mind Space:
 * - full-text locale istantanea (zero latenza mentre l'utente digita);
 * - espansione semantica opzionale via AI, attivata solo quando l'utente
 *   invia la ricerca dalla PromptBar.
 */
interface SearchMindItemsUseCase {

    /** Filtro locale istantaneo (LIKE su titolo, riassunto, tag, attributi, ...). */
    fun search(query: String): Flow<List<MindItem>>

    fun getAll(): Flow<List<MindItem>>

    /**
     * Chiede al modello attivo sinonimi/parole correlate per [query].
     * Restituisce lista vuota se l'AI non è disponibile o non risponde.
     */
    suspend fun expandQuery(query: String): List<String>

    /** Unione reattiva dei risultati locali per query e termini espansi. */
    fun searchWithExpandedTerms(
        query: String,
        expandedTerms: List<String>
    ): Flow<List<MindItem>>

    /**
     * Corrispondenza in memoria: query locale diretta oppure uno dei termini
     * espansi dall'AI. Usata dalla griglia per filtrare istantaneamente.
     */
    fun matches(item: MindItem, query: String, expandedTerms: List<String>): Boolean
}

/** Implementazione basata su [MindItemRepository] e sul motore AI attivo. */
class SearchMindItemsUseCaseImpl(
    private val repository: MindItemRepository,
    private val aiEngineProvider: () -> AiEngine
) : SearchMindItemsUseCase {

    override fun search(query: String): Flow<List<MindItem>> = repository.searchLocal(query)

    override fun getAll(): Flow<List<MindItem>> = repository.getAll()

    override suspend fun expandQuery(query: String): List<String> {
        val clean = query.trim().replace(Regex("""\s+"""), " ")
        if (clean.length < 2) return emptyList()
        return try {
            val response = aiEngineProvider().analyze(
                AiRequest(
                    prompt = buildExpansionPrompt(clean),
                    feature = "Ricerca semantica",
                    freeform = true
                )
            )
            if (!response.success) return emptyList()
            val raw = response.summary?.takeIf { it.isNotBlank() }
                ?: response.rawJson?.takeIf { it.isNotBlank() }
                ?: return emptyList()
            val baseTokens = tokenize(clean).toSet()
            MindSpaceIntentParser.parseExpandedTerms(raw)
                .filter { term ->
                    val lower = term.lowercase(Locale.ITALIAN)
                    lower != clean.lowercase(Locale.ITALIAN) && lower !in baseTokens
                }
                .distinct()
                .take(6)
        } catch (e: Exception) {
            Timber.w(e, "SearchMindItemsUseCase: espansione semantica fallita")
            emptyList()
        }
    }

    override fun searchWithExpandedTerms(
        query: String,
        expandedTerms: List<String>
    ): Flow<List<MindItem>> {
        val clean = query.trim()
        val terms = expandedTerms
            .map { it.trim() }
            .filter { it.length >= 2 && !it.equals(clean, ignoreCase = true) }
            .distinct()
        if (clean.isEmpty() && terms.isEmpty()) return repository.getAll()
        if (terms.isEmpty()) return search(clean)
        val flows = buildList {
            if (clean.isNotEmpty()) add(search(clean))
            terms.forEach { add(search(it)) }
        }
        return combine(flows) { results ->
            val merged = LinkedHashMap<String, MindItem>()
            for (result in results) {
                for (item in result) {
                    if (!merged.containsKey(item.id)) merged[item.id] = item
                }
            }
            merged.values.toList()
        }
    }

    override fun matches(
        item: MindItem,
        query: String,
        expandedTerms: List<String>
    ): Boolean {
        if (MindSpaceCommandProcessor.matchesQuery(item, query)) return true
        return expandedTerms.any { term ->
            term.isNotBlank() && MindSpaceCommandProcessor.matchesQuery(item, term)
        }
    }

    private fun buildExpansionPrompt(query: String): String {
        val safe = query.replace("\"", "'").take(120)
        return buildString {
            appendLine("Expand this search query for a personal notes app (Mind Space) so related items can be found.")
            appendLine("Reply ONLY with plain-text lines in this format (no markdown, no JSON, no explanations):")
            appendLine("TERM: one short Italian keyword or synonym")
            appendLine("TERM: another related keyword")
            appendLine("Return 3 to 6 single words or very short expressions in Italian; include synonyms, related topics, categories and types of content.")
            appendLine("Do not repeat the original query. Do not add commentary.")
            appendLine()
            appendLine("Query: \"$safe\"")
            append("TERMS:")
        }
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase(Locale.ITALIAN)
            .split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.length >= 2 }
}
