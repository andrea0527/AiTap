package com.aitap.domain.usecase

import com.aitap.ai.engine.AiEngine
import com.aitap.ai.model.AiRequest
import com.aitap.ai.web.WebSearchClient
import com.aitap.ai.web.WebSearchResult
import com.aitap.di.AiBackend
import com.aitap.di.AppContainer
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.ItemType
import com.aitap.data.room.entities.MindItem
import com.aitap.domain.repository.MindItemRepository
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.firstOrNull
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Risposta composta dall'AI pronta per essere mostrata e salvata opzionalmente. */
data class ComposedAnswer(
    val title: String,
    val text: String,
    val collectionName: String? = null,
    val sourceItemIds: List<String> = emptyList()
)

/**
 * Risultato dell'elaborazione del testo digitato nella PromptBar AI del Mind Space.
 */
sealed interface MindSpaceCommandResult {

    /** Non è un comando: è una normale query di ricerca (filtro live sulla griglia). */
    data class Search(val query: String) : MindSpaceCommandResult

    /**
     * Comando riconosciuto ed eseguito sul DB.
     *
     * @param message messaggio di conferma da mostrare nello SnackbarHost.
     * @param requestIndexing true se la UI deve avviare subito la catalogazione AI in background.
     * @param canUndo true se l'operazione appena eseguita può essere annullata con "Annulla".
     * @param composedAnswer risposta testuale composta dall'AI (da mostrare e salvare opzionalmente).
     */
    data class Executed(
        val message: String,
        val requestIndexing: Boolean = false,
        val canUndo: Boolean = false,
        val composedAnswer: ComposedAnswer? = null
    ) : MindSpaceCommandResult

    /** Comando riconosciuto ma non eseguibile (parametri mancanti, nessun elemento trovato, ...). */
    data class Failed(val message: String) : MindSpaceCommandResult
}

/**
 * Mini-orchestratore del Mind Space.
 *
 * 1. I comandi locali deterministici (sposta, tagga, crea raccolta, archivia,
 *    elimina, classifica, annulla) non richiedono AI.
 * 2. Le richieste in linguaggio naturale vengono tradotte dal modello AI attivo
 *    in un intento strutturato CHIAVE: valore (`ACTION/TARGET/FILTER/EXTRA`).
 * 3. Tutte le modifiche al DB (raccolte, associazioni MindItemCollection,
 *    attributi, note) sono eseguite in Kotlin in modo deterministico e
 *    registrate in uno stack di undo.
 * 4. Raggruppamento e arricchimento procedono a piccoli batch (3-5 item con
 *    Gemini Nano) con callback di avanzamento reale.
 */
class MindSpaceCommandProcessor(
    private val repository: MindItemRepository,
    private val aiEngineProvider: () -> AiEngine = { AppContainer.aiEngine },
    private val smallModelActiveProvider: suspend () -> Boolean = {
        runCatching { AppContainer.activeBackends().contains(AiBackend.GEMINI_NANO) }
            .getOrDefault(false)
    },
    private val webResultsProvider: suspend (String) -> List<WebSearchResult> = { query ->
        WebSearchClient.briefSearch(query, maxResults = 1).results
    },
    private val webSearchEnabledProvider: suspend () -> Boolean = {
        runCatching { AppContainer.settingsDataStore.webSearchEnabled.firstOrNull() ?: false }.getOrDefault(false)
    },
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    // -----------------------------------------------------------------------
    // Stack di undo
    // -----------------------------------------------------------------------

    private data class UndoSnapshot(
        val label: String,
        val collectionsBefore: Map<String, Collection?>,
        val collectionItemsBefore: Map<String, Set<String>>,
        val itemsBefore: Map<String, MindItem>,
        val itemIdsToDelete: Set<String>
    ) {
        fun isEmpty(): Boolean =
            collectionsBefore.isEmpty() && collectionItemsBefore.isEmpty() &&
                itemsBefore.isEmpty() && itemIdsToDelete.isEmpty()
    }

    private inner class UndoRecorder {
        val collectionsBefore = LinkedHashMap<String, Collection?>()
        val collectionItemsBefore = LinkedHashMap<String, Set<String>>()
        val itemsBefore = LinkedHashMap<String, MindItem>()
        val itemIdsToDelete = LinkedHashSet<String>()

        suspend fun recordCollection(id: String) {
            if (!collectionsBefore.containsKey(id)) {
                collectionsBefore[id] = repository.getCollection(id)
            }
            recordCollectionItems(id)
        }

        suspend fun recordCollectionItems(id: String) {
            if (!collectionItemsBefore.containsKey(id)) {
                collectionItemsBefore[id] = repository.getCollectionItemIds(id).toSet()
            }
        }

        fun recordItem(item: MindItem) {
            if (!itemsBefore.containsKey(item.id)) itemsBefore[item.id] = item
        }

        fun recordItemToDelete(id: String) {
            itemIdsToDelete.add(id)
        }

        fun build(label: String): UndoSnapshot = UndoSnapshot(
            label = label,
            collectionsBefore = collectionsBefore.toMap(),
            collectionItemsBefore = collectionItemsBefore.toMap(),
            itemsBefore = itemsBefore.toMap(),
            itemIdsToDelete = itemIdsToDelete.toSet()
        )
    }

    private val undoStack = ArrayDeque<UndoSnapshot>()
    private val undoLock = Any()

    private fun pushUndo(snapshot: UndoSnapshot) {
        if (snapshot.isEmpty()) return
        synchronized(undoLock) {
            undoStack.addLast(snapshot)
            while (undoStack.size > MAX_UNDO_STEPS) undoStack.removeFirst()
        }
    }

    fun hasUndo(): Boolean = synchronized(undoLock) { undoStack.isNotEmpty() }

    /** Annulla l'ultima operazione registrata (ripristino deterministico su Room). */
    suspend fun undoLast(): MindSpaceCommandResult {
        val snapshot = synchronized(undoLock) { undoStack.removeLastOrNull() }
            ?: return MindSpaceCommandResult.Failed("Nessuna operazione da annullare.")
        return try {
            applyUndo(snapshot)
            MindSpaceCommandResult.Executed(
                message = "Annullato: ${snapshot.label}.",
                canUndo = hasUndo()
            )
        } catch (e: Exception) {
            Timber.e(e, "MindSpaceCommandProcessor: undo fallito")
            MindSpaceCommandResult.Failed("Impossibile annullare l'ultima operazione.")
        }
    }

    private suspend fun applyUndo(snapshot: UndoSnapshot) {
        // 1. Ripristina gli item modificati (attributi, tag, categoria, ...).
        snapshot.itemsBefore.values.forEach { repository.update(it) }
        // 2. Elimina gli item creati dall'operazione (es. nota composta).
        snapshot.itemIdsToDelete.forEach { id ->
            repository.getById(id)?.let { repository.delete(it) }
        }
        // 3. Ripristina le raccolte modificate/create/eliminate e le loro associazioni.
        for ((id, before) in snapshot.collectionsBefore) {
            if (before == null) {
                repository.deleteCollection(id)
            } else {
                repository.saveCollection(before)
                val previousIds = snapshot.collectionItemsBefore[id].orEmpty()
                val currentIds = repository.getCollectionItemIds(id).toSet()
                val toRemove = currentIds - previousIds
                val toAdd = previousIds - currentIds
                if (toRemove.isNotEmpty()) repository.removeItemsFromCollection(id, toRemove.toList())
                if (toAdd.isNotEmpty()) repository.addItemsToCollection(id, toAdd.toList())
            }
        }
        // 4. Ripristina le associazioni di raccolte esistenti non ricreate sopra.
        for ((id, previousIds) in snapshot.collectionItemsBefore) {
            if (snapshot.collectionsBefore.containsKey(id)) continue
            repository.getCollection(id) ?: continue
            val currentIds = repository.getCollectionItemIds(id).toSet()
            val toRemove = currentIds - previousIds
            val toAdd = previousIds - currentIds
            if (toRemove.isNotEmpty()) repository.removeItemsFromCollection(id, toRemove.toList())
            if (toAdd.isNotEmpty()) repository.addItemsToCollection(id, toAdd.toList())
        }
    }

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------

    /**
     * Elabora [input] e restituisce il risultato per la UI.
     * [onProgress] riceve aggiornamenti reali durante elaborazioni batch.
     */
    suspend fun process(
        input: String,
        onProgress: (String) -> Unit = {}
    ): MindSpaceCommandResult {
        val text = input.trim()
        if (text.isEmpty()) return MindSpaceCommandResult.Search("")

        // 1. Comandi locali deterministici (nessuna AI).
        parseLocalCommand(text)?.let { return executeLocal(it, onProgress) }

        // 2. Testo normale → ricerca live istantanea.
        if (!shouldUseOrchestrator(text)) return MindSpaceCommandResult.Search(text)

        // 3. Richiesta naturale → intento strutturato CHIAVE: valore.
        val existingCollections = runCatching { repository.getCollections().map { it.name } }
            .getOrDefault(emptyList())
        onProgress("Interpretazione della richiesta…")
        val intent = interpretWithAi(text, existingCollections)
            ?: MindSpaceIntentParser.localFallbackIntent(text)
            ?: return if (looksLikeCommand(text)) {
                MindSpaceCommandResult.Failed(HELP_MESSAGE)
            } else {
                MindSpaceCommandResult.Search(text)
            }

        return executeIntent(intent, text, onProgress)
    }

    private suspend fun interpretWithAi(
        userText: String,
        existingCollections: List<String>
    ): MindSpaceIntent? {
        return try {
            val prompt = MindSpaceIntentParser.buildPrompt(userText, existingCollections)
            val response = aiEngineProvider().analyze(
                AiRequest(prompt = prompt, feature = "Mind Space", freeform = true)
            )
            if (!response.success) return null
            val raw = response.summary?.takeIf { it.isNotBlank() }
                ?: response.rawJson?.takeIf { it.isNotBlank() }
                ?: return null
            MindSpaceIntentParser.parse(raw)
        } catch (e: Exception) {
            Timber.w(e, "MindSpaceCommandProcessor: interpretazione AI fallita")
            null
        }
    }

    private suspend fun executeIntent(
        intent: MindSpaceIntent,
        originalText: String,
        onProgress: (String) -> Unit
    ): MindSpaceCommandResult = when (intent.action) {
        MindSpaceAction.SEARCH ->
            MindSpaceCommandResult.Search(
                intent.target?.takeIf { it.isNotBlank() } ?: originalText
            )

        MindSpaceAction.CREATE_COLLECTION -> createCollectionFromIntent(intent)
        MindSpaceAction.GROUP_BY_TOPIC -> groupByTopic(intent, originalText, onProgress)
        MindSpaceAction.MERGE_INTO_LIST -> mergeIntoList(intent, originalText, onProgress)
        MindSpaceAction.ENRICH_WEB -> enrichItemsWithWeb(intent, originalText, onProgress)
        MindSpaceAction.COMPOSE_ANSWER -> composeAnswer(intent, originalText, onProgress)
    }

    // -----------------------------------------------------------------------
    // Parsing locale deterministico
    // -----------------------------------------------------------------------

    private sealed interface ParsedCommand {
        data class Search(val query: String) : ParsedCommand
        data class MoveToCategory(val target: String, val category: String) : ParsedCommand
        data class AddTag(val target: String, val tag: String) : ParsedCommand
        data class CreateCollection(val name: String) : ParsedCommand
        data class ArchivePastEvents(val nowMillis: Long) : ParsedCommand
        data class DeleteArchived(val cutoffMillis: Long?) : ParsedCommand
        data class ClassifyAll(val requestIndexing: Boolean = true) : ParsedCommand
        data object UndoLast : ParsedCommand
    }

    private fun parseLocalCommand(text: String): ParsedCommand? {
        val clean = text.trim().trimEnd('.', '!', '?')
        val lower = clean.lowercase(Locale.ITALIAN)

        // --- "cerca <query>" / "trova <query>" ---
        SEARCH_PREFIX_REGEX.matchEntire(clean)?.let { match ->
            val query = match.groupValues[1].trim()
            if (query.isNotBlank()) return ParsedCommand.Search(query)
        }

        // --- "annulla" / "annulla ultima operazione" ---
        if (UNDO_REGEX.matches(lower) || lower == "undo") {
            return ParsedCommand.UndoLast
        }

        // --- "crea raccolta <Nome>": solo se il nome non è un criterio ("con ...", "di ...") ---
        CREATE_COLLECTION_REGEX.matchEntire(clean)?.let { match ->
            val rawName = match.groupValues[1].trim()
            val lowerName = rawName.lowercase(Locale.ITALIAN)
            val looksLikeCriteria = CREATE_CRITERIA_PREFIXES.any { lowerName.startsWith(it) }
            if (rawName.isNotBlank() && !looksLikeCriteria) {
                val name = cleanName(rawName)
                if (name.isNotBlank()) return ParsedCommand.CreateCollection(name)
            }
        }

        // --- "archivia eventi passati" ---
        if (ARCHIVE_PAST_EVENTS_REGEX.matches(lower)) {
            return ParsedCommand.ArchivePastEvents(nowProvider())
        }

        // --- "elimina archiviati più vecchi di N giorni/settimane/mesi" ---
        DELETE_ARCHIVED_OLDER_REGEX.matchEntire(lower)?.let { match ->
            val amount = match.groupValues[1].toLongOrNull()
            val unit = match.groupValues[2]
            if (amount != null && amount > 0) {
                val days = when {
                    unit.startsWith("giorn") -> amount
                    unit.startsWith("settiman") -> amount * 7L
                    else -> amount * 30L
                }
                val cutoff = nowProvider() - days * 24L * 60L * 60L * 1000L
                return ParsedCommand.DeleteArchived(cutoff)
            }
            return ParsedCommand.DeleteArchived(null)
        }

        // --- "elimina archiviati" / "svuota archivio" ---
        if (DELETE_ARCHIVED_REGEX.matches(lower) || EMPTY_ARCHIVE_REGEX.matches(lower)) {
            return ParsedCommand.DeleteArchived(null)
        }

        // --- "tagga <target> con <tag>" / "aggiungi tag <tag> a <target>" ---
        TAG_VERB_REGEX.matchEntire(clean)?.let { match ->
            val target = match.groupValues[1].trim()
            val tag = cleanTag(match.groupValues[2])
            if (target.isNotBlank() && tag.isNotBlank()) {
                return ParsedCommand.AddTag(target, tag)
            }
        }
        ADD_TAG_REGEX.matchEntire(clean)?.let { match ->
            val tag = cleanTag(match.groupValues[1])
            val target = match.groupValues[2].trim()
            if (target.isNotBlank() && tag.isNotBlank()) {
                return ParsedCommand.AddTag(target, tag)
            }
        }

        // --- "classifica tutto" / "riclassifica tutto" ---
        if (CLASSIFY_ALL_REGEX.matches(lower)) {
            return ParsedCommand.ClassifyAll()
        }

        // --- "sposta <target> in <Categoria>" (e verbi equivalenti) ---
        MOVE_TO_CATEGORY_REGEX.matchEntire(clean)?.let { match ->
            val target = match.groupValues[1].trim()
            val category = cleanName(match.groupValues[2])
            if (target.isNotBlank() && category.isNotBlank()) {
                return ParsedCommand.MoveToCategory(target, category)
            }
        }

        return null
    }

    private fun cleanName(raw: String): String {
        return raw.trim()
            .trim('"', '\'', '«', '»', '“', '”')
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ITALIAN) else it.toString() }
    }

    private fun cleanTag(raw: String): String {
        return raw.trim().trim('"', '\'', '#').trim()
    }

    private fun looksLikeCommand(text: String): Boolean {
        val firstWord = text.trim()
            .lowercase(Locale.ITALIAN)
            .substringBefore(' ')
        return firstWord in COMMAND_VERBS
    }

    private fun shouldUseOrchestrator(text: String): Boolean {
        if (looksLikeCommand(text)) return true
        val lower = text.trim().lowercase(Locale.ITALIAN)
        if (lower.endsWith("?")) return true
        return ORCHESTRATOR_HINTS.any { lower.contains(it) }
    }

    // -----------------------------------------------------------------------
    // Esecuzione comandi locali
    // -----------------------------------------------------------------------

    private suspend fun executeLocal(
        command: ParsedCommand,
        onProgress: (String) -> Unit
    ): MindSpaceCommandResult = when (command) {
        is ParsedCommand.Search -> MindSpaceCommandResult.Search(command.query)

        is ParsedCommand.ArchivePastEvents -> {
            repository.archivePastEvents(command.nowMillis)
            MindSpaceCommandResult.Executed("Eventi passati archiviati.")
        }

        is ParsedCommand.DeleteArchived -> {
            if (command.cutoffMillis != null) {
                repository.deleteArchivedOlderThan(command.cutoffMillis)
                MindSpaceCommandResult.Executed("Eliminati gli elementi archiviati più vecchi.")
            } else {
                repository.deleteAllArchived()
                MindSpaceCommandResult.Executed("Elementi archiviati eliminati.")
            }
        }

        is ParsedCommand.CreateCollection -> createEmptyCollection(command.name)

        is ParsedCommand.ClassifyAll -> classifyAll(command.requestIndexing)
        is ParsedCommand.MoveToCategory -> moveToCategory(command.target, command.category)
        is ParsedCommand.AddTag -> addTag(command.target, command.tag)
        ParsedCommand.UndoLast -> undoLast()
    }

    private suspend fun createEmptyCollection(name: String): MindSpaceCommandResult {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            return MindSpaceCommandResult.Failed(
                "Specifica il nome della raccolta (es. \"crea raccolta Viaggi\")."
            )
        }
        val existing = repository.getCollections().firstOrNull {
            it.name.equals(trimmed, ignoreCase = true)
        }
        if (existing != null) {
            return MindSpaceCommandResult.Executed("La raccolta \"${existing.name}\" esiste già.")
        }
        val undo = UndoRecorder()
        ensureCollectionForIntent(trimmed, description = null, queryHint = null, undo = undo)
        pushUndo(undo.build("Creazione raccolta \"$trimmed\""))
        return MindSpaceCommandResult.Executed("Raccolta \"$trimmed\" creata.", canUndo = true)
    }

    private suspend fun classifyAll(requestIndexing: Boolean): MindSpaceCommandResult {
        val items = repository.getAllOnce()
        if (items.isEmpty()) {
            return MindSpaceCommandResult.Executed("Nessun elemento da classificare.")
        }
        items.forEach { item ->
            if (item.isProcessed) {
                repository.update(item.copy(isProcessed = false))
            }
        }
        return MindSpaceCommandResult.Executed(
            message = "Classificazione AI avviata per ${items.size} elementi.",
            requestIndexing = requestIndexing
        )
    }

    private suspend fun moveToCategory(target: String, category: String): MindSpaceCommandResult {
        val newCategory = category.trim()
        if (newCategory.isBlank()) {
            return MindSpaceCommandResult.Failed("Specifica la categoria di destinazione.")
        }
        val ordered = repository.getAllOnce()
        val targets = resolveTargets(ordered, target)
        if (targets.isEmpty()) {
            return MindSpaceCommandResult.Failed("Nessun elemento corrisponde a \"$target\".")
        }
        val undo = UndoRecorder()
        targets.forEach { item ->
            undo.recordItem(item)
            repository.updateCategoryAndTags(item.id, newCategory, item.tags)
        }
        pushUndo(undo.build("Spostamento in \"$newCategory\""))
        val label = if (targets.size == 1) "elemento spostato" else "elementi spostati"
        return MindSpaceCommandResult.Executed(
            "${targets.size} $label in \"$newCategory\".",
            canUndo = true
        )
    }

    private suspend fun addTag(target: String, rawTag: String): MindSpaceCommandResult {
        val tag = cleanTag(rawTag)
        if (tag.isBlank()) {
            return MindSpaceCommandResult.Failed("Specifica il tag da aggiungere.")
        }
        val ordered = repository.getAllOnce()
        val targets = resolveTargets(ordered, target)
        if (targets.isEmpty()) {
            return MindSpaceCommandResult.Failed("Nessun elemento corrisponde a \"$target\".")
        }
        val undo = UndoRecorder()
        var changed = 0
        targets.forEach { item ->
            val current = parseTags(item.tags)
            if (current.none { it.equals(tag, ignoreCase = true) }) {
                undo.recordItem(item)
                val updatedTags = current + tag
                repository.updateCategoryAndTags(item.id, item.category, gson.toJson(updatedTags))
                changed++
            }
        }
        if (changed > 0) pushUndo(undo.build("Aggiunta tag \"$tag\""))
        return if (changed == 0) {
            MindSpaceCommandResult.Executed(
                "Il tag \"#$tag\" è già presente su ${targets.size} elementi."
            )
        } else {
            val label = if (changed == 1) "elemento" else "elementi"
            MindSpaceCommandResult.Executed(
                "Tag \"#$tag\" aggiunto a $changed $label.",
                canUndo = true
            )
        }
    }

    private fun resolveTargets(items: List<MindItem>, target: String): List<MindItem> {
        val normalized = target.trim().lowercase(Locale.ITALIAN)
        val isWildcard = normalized.startsWith("tutt") ||
            normalized == "ogni cosa" ||
            normalized == "all" ||
            normalized == "everything"
        if (isWildcard) {
            return when {
                "event" in normalized -> items.filter { it.type == ItemType.EVENT }
                "not" in normalized -> items.filter { it.type == ItemType.NOTE }
                "screenshot" in normalized || "cattur" in normalized ->
                    items.filter { it.type == ItemType.SCREENSHOT }
                else -> items
            }
        }
        return items.filter { matchesQuery(it, target) }
    }

    // -----------------------------------------------------------------------
    // Azioni del mini-orchestratore
    // -----------------------------------------------------------------------

    private suspend fun createCollectionFromIntent(intent: MindSpaceIntent): MindSpaceCommandResult {
        val name = resolveCollectionName(intent, default = "")
        if (name.isBlank()) {
            return MindSpaceCommandResult.Failed("Specifica il nome della raccolta da creare.")
        }
        val existing = repository.getCollectionByName(name)
        if (existing != null) {
            return MindSpaceCommandResult.Executed("La raccolta \"${existing.name}\" esiste già.")
        }
        val undo = UndoRecorder()
        ensureCollectionForIntent(name, describeIntent(intent), intent.filter, undo)
        pushUndo(undo.build("Creazione raccolta \"$name\""))
        return MindSpaceCommandResult.Executed("Raccolta \"$name\" creata.", canUndo = true)
    }

    private suspend fun groupByTopic(
        intent: MindSpaceIntent,
        originalText: String,
        onProgress: (String) -> Unit
    ): MindSpaceCommandResult {
        val rawName = resolveCollectionName(intent, default = "")
        val groupingAll = rawName.isBlank() ||
            rawName.lowercase(Locale.ITALIAN) in GENERIC_GROUP_NAMES ||
            (intent.target.isNullOrBlank() && intent.filter.isNullOrBlank())
        if (groupingAll) return groupByCategories(onProgress)

        val name = MindSpaceHeuristics.cleanCollectionName(rawName) ?: rawName
        val items = selectItems(intent, originalText)
        if (items.isEmpty()) {
            return MindSpaceCommandResult.Failed(
                "Nessun elemento corrisponde a \"${intent.target ?: intent.filter ?: originalText}\"."
            )
        }
        val undo = UndoRecorder()
        return try {
            val (collection, _) = ensureCollectionForIntent(
                name = name,
                description = describeIntent(intent),
                queryHint = intent.filter,
                undo = undo
            )
            val batchSize = currentBatchSize()
            var linked = 0
            onProgress("Raggruppamento in \"${collection.name}\"…")
            items.chunked(batchSize).forEach { batch ->
                undo.recordCollectionItems(collection.id)
                repository.addItemsToCollection(collection.id, batch.map { it.id })
                linked += batch.size
                onProgress("Raggruppamento: $linked/${items.size} elementi in \"${collection.name}\"")
            }
            pushUndo(undo.build("Raggruppamento in \"${collection.name}\""))
            MindSpaceCommandResult.Executed(
                message = "${items.size} elementi raggruppati in \"${collection.name}\".",
                canUndo = true
            )
        } catch (e: Exception) {
            Timber.e(e, "MindSpaceCommandProcessor: raggruppamento fallito")
            MindSpaceCommandResult.Failed("Raggruppamento non riuscito.")
        }
    }

    /** Raggruppamento per categoria quando l'utente chiede di organizzare tutto. */
    private suspend fun groupByCategories(onProgress: (String) -> Unit): MindSpaceCommandResult {
        val active = repository.getAllOnce().filter { !it.isArchived && !it.category.isNullOrBlank() }
        if (active.isEmpty()) {
            return MindSpaceCommandResult.Failed("Nessun elemento con una categoria da raggruppare.")
        }
        val groups = active.groupBy { it.category!!.trim() }
            .filterKeys { it.isNotBlank() }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
        if (groups.isEmpty()) {
            return MindSpaceCommandResult.Failed("Nessun elemento con una categoria da raggruppare.")
        }
        val undo = UndoRecorder()
        val batchSize = currentBatchSize()
        var done = 0
        val touched = mutableListOf<String>()
        return try {
            for ((category, items) in groups) {
                val (collection, _) = ensureCollectionForIntent(
                    name = category,
                    description = "Raggruppamento automatico per categoria",
                    queryHint = category,
                    undo = undo
                )
                touched.add(collection.name)
                items.chunked(batchSize).forEach { batch ->
                    undo.recordCollectionItems(collection.id)
                    repository.addItemsToCollection(collection.id, batch.map { it.id })
                    done += batch.size
                    onProgress("Raggruppamento: $done/${active.size} elementi in \"${collection.name}\"")
                }
            }
            pushUndo(undo.build("Raggruppamento per categoria"))
            MindSpaceCommandResult.Executed(
                message = "Elementi raggruppati in ${touched.size} raccolte.",
                canUndo = true
            )
        } catch (e: Exception) {
            Timber.e(e, "MindSpaceCommandProcessor: raggruppamento per categoria fallito")
            MindSpaceCommandResult.Failed("Raggruppamento non riuscito.")
        }
    }

    private suspend fun mergeIntoList(
        intent: MindSpaceIntent,
        originalText: String,
        onProgress: (String) -> Unit
    ): MindSpaceCommandResult {
        val name = MindSpaceHeuristics.cleanCollectionName(resolveCollectionName(intent, default = "Elenco"))
            ?: "Elenco"
        val terms = topicTerms(intent)
        val allCollections = repository.getCollections()
        val targetExisting = allCollections.firstOrNull { it.name.equals(name, ignoreCase = true) }
        val legacyCollections = allCollections.filter { col ->
            col.id != targetExisting?.id && collectionMatchesTerms(col, terms)
        }
        val selectedItems = selectItems(intent, originalText)
        val legacyItemIds = legacyCollections.flatMap { repository.getCollectionItemIds(it.id) }
        if (selectedItems.isEmpty() && legacyCollections.isEmpty() && targetExisting == null) {
            return MindSpaceCommandResult.Failed(
                "Nessun elemento o raccolta corrisponde a \"${intent.target ?: intent.filter ?: originalText}\"."
            )
        }

        val undo = UndoRecorder()
        return try {
            val requestedAttrs = MindSpaceIntentParser.parseRequestedAttributes(intent.extra.orEmpty())
                .filterNot { it in GENERIC_EXTRA_WORDS }
            val description = if (requestedAttrs.isNotEmpty()) {
                "Elenco con ${requestedAttrs.joinToString(", ")}"
            } else {
                describeIntent(intent)
            }
            val (target, _) = ensureCollectionForIntent(
                name = name,
                description = description,
                queryHint = intent.filter,
                undo = undo
            )

            // Unione di eventuali raccolte esistenti sullo stesso tema nella raccolta target.
            legacyCollections.forEach { legacy ->
                undo.recordCollection(legacy.id)
                repository.deleteCollection(legacy.id)
            }

            val idsToAssign = (selectedItems.map { it.id } + legacyItemIds).distinct()
            val batchSize = currentBatchSize()
            var linked = 0
            onProgress("Unione in \"${target.name}\"…")
            idsToAssign.chunked(batchSize).forEach { batch ->
                undo.recordCollectionItems(target.id)
                repository.addItemsToCollection(target.id, batch)
                linked += batch.size
                onProgress("Unione: $linked/${idsToAssign.size} elementi in \"${target.name}\"")
            }

            var enrichedCount = 0
            var missingCount = 0
            val webEnrichmentEnabled = webSearchEnabledProvider()
            if (requestedAttrs.isNotEmpty() && webEnrichmentEnabled) {
                val activeById = repository.getAllOnce().associateBy { it.id }
                val targetItems = idsToAssign.mapNotNull { activeById[it] }
                val outcome = enrichItems(
                    items = targetItems,
                    requestedAttrs = requestedAttrs,
                    topicHint = topicHintForEnrich(intent, target.name),
                    onProgress = onProgress,
                    undo = undo
                )
                enrichedCount = outcome.enriched
                missingCount = outcome.notFound + outcome.failed
            }

            pushUndo(undo.build("Unione in \"${target.name}\""))
            val message = buildString {
                append("${idsToAssign.size} elementi uniti in \"${target.name}\"")
                if (legacyCollections.isNotEmpty()) {
                    append(" (${legacyCollections.size} raccolte accorpate)")
                }
                if (requestedAttrs.isNotEmpty()) {
                    if (webEnrichmentEnabled) {
                        append("; $enrichedCount arricchiti con ${requestedAttrs.joinToString(", ")}")
                    } else {
                        append("; arricchimento web saltato (ricerca web disattivata)")
                    }
                }
                if (missingCount > 0) append(", $missingCount senza dati trovati")
                append('.')
            }
            MindSpaceCommandResult.Executed(message = message, canUndo = true)
        } catch (e: Exception) {
            Timber.e(e, "MindSpaceCommandProcessor: unione fallita")
            MindSpaceCommandResult.Failed("Unione non riuscita.")
        }
    }

    private suspend fun enrichItemsWithWeb(
        intent: MindSpaceIntent,
        originalText: String,
        onProgress: (String) -> Unit
    ): MindSpaceCommandResult {
        if (!webSearchEnabledProvider()) {
            return MindSpaceCommandResult.Failed(
                "Ricerca web disattivata: abilitala nelle Impostazioni per arricchire gli elementi dal web."
            )
        }
        val requestedAttrs = MindSpaceIntentParser.parseRequestedAttributes(intent.extra.orEmpty())
            .filterNot { it in GENERIC_EXTRA_WORDS }
            .ifEmpty { listOf("genere", "anno") }
        val items = selectItems(intent, originalText)
        if (items.isEmpty()) {
            return MindSpaceCommandResult.Failed(
                "Nessun elemento corrisponde a \"${intent.target ?: intent.filter ?: originalText}\"."
            )
        }
        val undo = UndoRecorder()
        return try {
            onProgress("Arricchimento web di ${items.size} elementi…")
            val outcome = enrichItems(
                items = items,
                requestedAttrs = requestedAttrs,
                topicHint = topicHintForEnrich(intent, intent.target.orEmpty()),
                onProgress = onProgress,
                undo = undo
            )
            if (outcome.enriched == 0 && outcome.skipped == 0) {
                MindSpaceCommandResult.Failed(
                    "Nessun dato trovato per ${requestedAttrs.joinToString(", ")}."
                )
            } else {
                pushUndo(undo.build("Arricchimento web (${requestedAttrs.joinToString(", ")})"))
                val message = buildString {
                    append("${outcome.enriched} elementi arricchiti con ${requestedAttrs.joinToString(", ")}")
                    if (outcome.skipped > 0) append(" (${outcome.skipped} già completi)")
                    if (outcome.notFound > 0) append(", ${outcome.notFound} senza risultati web")
                    if (outcome.failed > 0) append(", ${outcome.failed} non interpretati")
                    append('.')
                }
                MindSpaceCommandResult.Executed(
                    message = message,
                    canUndo = outcome.enriched > 0
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "MindSpaceCommandProcessor: arricchimento fallito")
            MindSpaceCommandResult.Failed("Arricchimento web non riuscito.")
        }
    }

    private data class EnrichOutcome(
        val enriched: Int = 0,
        val skipped: Int = 0,
        val notFound: Int = 0,
        val failed: Int = 0
    )

    /**
     * Arricchisce gli item con attributi estratti dal web + modello attivo.
     * Salva in attributesJson (merge, senza toccare note personali) e aggiunge
     * i valori come tag. Procede a batch da 3-5 elementi con progresso reale.
     */
    private suspend fun enrichItems(
        items: List<MindItem>,
        requestedAttrs: List<String>,
        topicHint: String?,
        onProgress: (String) -> Unit,
        undo: UndoRecorder
    ): EnrichOutcome {
        if (items.isEmpty() || requestedAttrs.isEmpty()) return EnrichOutcome()
        val batchSize = currentBatchSize()
        var enriched = 0
        var skipped = 0
        var notFound = 0
        var failed = 0
        var done = 0

        items.chunked(batchSize).forEach { batch ->
            for (item in batch) {
                val title = item.title?.trim().orEmpty()
                    .ifBlank { item.summary?.trim().orEmpty().take(60) }
                    .ifBlank { "Elemento" }
                onProgress("Arricchimento web ${done + 1}/${items.size}: $title")
                val existingAttrs = readAttributes(item)
                val missing = requestedAttrs.filter { existingAttrs[it].isNullOrBlank() }
                if (missing.isEmpty()) {
                    skipped++
                } else {
                    val webResults = runCatching {
                        webResultsProvider(buildWebQuery(title, topicHint))
                    }.getOrDefault(emptyList())
                    val top = webResults.firstOrNull()
                    if (top == null || (top.title.isBlank() && top.snippet.isBlank())) {
                        notFound++
                    } else {
                        val cleanSnippet = WebSearchClient.cleanSnippet(
                            top.title,
                            top.snippet,
                            maxLength = 160
                        )
                        val cleanTitle = top.title.replace(Regex("""\s+"""), " ").trim()
                        val webContext = if (cleanSnippet.isBlank()) {
                            cleanTitle
                        } else {
                            "$cleanTitle — $cleanSnippet"
                        }
                        val prompt = buildEnrichPrompt(item, title, missing, webContext)
                        val response = runCatching {
                            aiEngineProvider().analyze(
                                AiRequest(
                                    prompt = prompt,
                                    feature = "Arricchimento web",
                                    freeform = true
                                )
                            )
                        }.getOrNull()
                        val raw = if (response != null && response.success) {
                            response.summary?.takeIf { it.isNotBlank() }
                                ?: response.rawJson?.takeIf { it.isNotBlank() }
                        } else null
                        val extracted = if (raw != null) {
                            MindSpaceIntentParser.parseAttributeValues(raw, missing)
                        } else {
                            emptyMap()
                        }
                        if (extracted.isEmpty()) {
                            failed++
                        } else {
                            val merged = LinkedHashMap(existingAttrs)
                            var changed = false
                            extracted.forEach { (key, value) ->
                                if (value.isNotBlank() && merged[key] != value) {
                                    merged[key] = value
                                    changed = true
                                }
                            }
                            if (!changed) {
                                skipped++
                            } else {
                                val existingTags = parseTags(item.tags).toMutableList()
                                extracted.values.forEach { value ->
                                    val tag = value.trim().lowercase(Locale.ITALIAN).take(30)
                                    if (tag.isNotBlank() && existingTags.none { it.equals(tag, true) }) {
                                        existingTags.add(tag)
                                    }
                                }
                                undo.recordItem(item)
                                // Solo attributesJson e tags: titolo, note, riassunto e
                                // highlights personali restano intatti.
                                repository.update(
                                    item.copy(
                                        attributesJson = gson.toJson(merged),
                                        tags = gson.toJson(existingTags.distinct()),
                                        updatedAt = nowProvider()
                                    )
                                )
                                enriched++
                            }
                        }
                    }
                }
                done++
                onProgress("Arricchimento web $done/${items.size} completato")
            }
        }
        return EnrichOutcome(enriched = enriched, skipped = skipped, notFound = notFound, failed = failed)
    }

    private fun buildWebQuery(title: String, topicHint: String?): String {
        val cleanTitle = title.replace(Regex("""\s+"""), " ").trim().take(70)
        val hint = topicHint?.replace(Regex("""\s+"""), " ")?.trim()
            ?.takeIf { it.isNotBlank() && !cleanTitle.contains(it, ignoreCase = true) }
            ?.take(30)
        return listOfNotNull(cleanTitle, hint).joinToString(" ").take(100)
    }

    private fun buildEnrichPrompt(
        item: MindItem,
        title: String,
        attrs: List<String>,
        webContext: String
    ): String = buildString {
        appendLine("Estrai i dati richiesti su questo elemento usando SOLO il contesto web fornito.")
        appendLine("Attributi richiesti: ${attrs.joinToString(", ")}")
        appendLine("Titolo: $title")
        item.category?.takeIf { it.isNotBlank() }?.let { appendLine("Categoria: $it") }
        item.summary?.takeIf { it.isNotBlank() }?.let { appendLine("Riassunto: ${it.take(220)}") }
        appendLine("Contesto web: ${webContext.take(420)}")
        appendLine(
            "Rispondi SOLO con righe CHIAVE: valore, una per attributo richiesto " +
                "(es. ${attrs.first().uppercase(Locale.ITALIAN)}: valore). " +
                "Se un dato non è sicuro scrivi NESSUNO. Nessun altro testo."
        )
    }.trim()

    private fun topicHintForEnrich(intent: MindSpaceIntent, fallbackName: String): String? {
        val raw = intent.target?.takeIf { it.isNotBlank() } ?: intent.filter?.takeIf { it.isNotBlank() }
        val cleaned = raw?.let { MindSpaceHeuristics.stripLeadingArticles(it) }?.takeIf { it.isNotBlank() }
        return (cleaned ?: fallbackName.takeIf { it.isNotBlank() })?.lowercase(Locale.ITALIAN)
    }

    private suspend fun composeAnswer(
        intent: MindSpaceIntent,
        originalText: String,
        onProgress: (String) -> Unit
    ): MindSpaceCommandResult {
        val items = selectItems(intent, originalText)
        if (items.isEmpty()) {
            return MindSpaceCommandResult.Failed(
                "Nessun elemento pertinente per \"${intent.target ?: intent.filter ?: originalText}\"."
            )
        }
        val included = limitItemsForPrompt(items, maxChars = 3400)
        val context = included.mapIndexed { idx, item -> formatItemForPrompt(idx + 1, item) }
            .joinToString("\n")
        val prompt = buildString {
            appendLine("Rispondi alla richiesta dell'utente usando SOLO gli elementi del Mind Space elencati sotto.")
            appendLine("Richiesta: ${originalText.trim()}")
            intent.extra?.takeIf { it.isNotBlank() }?.let { appendLine("Consegna: $it") }
            appendLine("Elementi disponibili (${included.size} di ${items.size}):")
            appendLine(context)
            if (included.size < items.size) {
                appendLine("(${items.size - included.size} elementi omessi per limite di spazio)")
            }
            appendLine()
            appendLine(
                "Produci una risposta in italiano chiara e organizzata (titolo breve, elenco o passi se utile). " +
                    "Cita i titoli degli elementi usati. Non inventare elementi assenti."
            )
        }.trim()

        onProgress("Composizione della risposta su ${included.size} elementi…")
        val response = runCatching {
            aiEngineProvider().analyze(
                AiRequest(prompt = prompt, feature = "Composizione", freeform = true)
            )
        }.getOrNull()
        val answer = if (response != null && response.success) {
            (response.summary?.takeIf { it.isNotBlank() }
                ?: response.rawJson?.takeIf { it.isNotBlank() })?.trim()
        } else null
        if (answer.isNullOrBlank()) {
            return MindSpaceCommandResult.Failed(
                "Impossibile comporre la risposta: ${response?.error ?: "motore AI non disponibile"}"
            )
        }

        val title = buildComposedTitle(intent)
        val collectionName = intent.target?.takeIf { it.isNotBlank() }
            ?.let { MindSpaceHeuristics.cleanCollectionName(it) }
        return MindSpaceCommandResult.Executed(
            message = "Proposta pronta (${included.size} elementi). Puoi salvarla nel Mind Space.",
            composedAnswer = ComposedAnswer(
                title = title,
                text = answer,
                collectionName = collectionName,
                sourceItemIds = included.map { it.id }
            )
        )
    }

    /**
     * Salva opzionalmente la risposta composta come nuova nota nel Mind Space,
     * collegandola alla raccolta di riferimento (creata se non esiste) e agli
     * elementi usati come fonti. Operazione annullabile.
     */
    suspend fun saveComposedAnswer(answer: ComposedAnswer): MindSpaceCommandResult {
        return try {
            val undo = UndoRecorder()
            val collectionName = answer.collectionName?.takeIf { it.isNotBlank() }
            val existingCollection = collectionName?.let { repository.getCollectionByName(it) }
            val targetCollection = if (existingCollection != null) {
                existingCollection
            } else if (collectionName != null) {
                val sortOrder = (repository.getCollections().maxOfOrNull { it.sortOrder } ?: 0) + 1
                val created = Collection(
                    name = collectionName,
                    queryHint = collectionName,
                    iconKey = MindSpaceHeuristics.guessIconKey(collectionName),
                    description = "Composizioni generate dall'AI",
                    isDynamic = true,
                    sortOrder = sortOrder
                )
                undo.recordCollection(created.id)
                repository.saveCollection(created)
                created
            } else null

            val note = MindItem(
                type = ItemType.NOTE,
                title = answer.title.take(70),
                summary = answer.text.replace(Regex("""\s+"""), " ").trim().take(220),
                extractedText = answer.text,
                category = collectionName ?: "Note",
                isProcessed = true,
                hasImageOnDisk = false
            )
            undo.recordItemToDelete(note.id)
            repository.insert(note)

            if (targetCollection != null) {
                undo.recordCollectionItems(targetCollection.id)
                repository.addItemsToCollection(
                    targetCollection.id,
                    listOf(note.id) + answer.sourceItemIds
                )
            }
            pushUndo(undo.build("Salvataggio risposta"))
            MindSpaceCommandResult.Executed(
                message = "Nota \"${note.title}\" salvata nel Mind Space.",
                canUndo = true
            )
        } catch (e: Exception) {
            Timber.e(e, "MindSpaceCommandProcessor: salvataggio risposta fallito")
            MindSpaceCommandResult.Failed("Impossibile salvare la risposta.")
        }
    }

    // -----------------------------------------------------------------------
    // Selezione item, raccolte e helper condivisi
    // -----------------------------------------------------------------------

    private suspend fun ensureCollectionForIntent(
        name: String,
        description: String?,
        queryHint: String?,
        undo: UndoRecorder
    ): Pair<Collection, Boolean> {
        val existing = repository.getCollections().firstOrNull {
            it.name.equals(name, ignoreCase = true)
        }
        if (existing != null) {
            val updated = existing.copy(
                description = existing.description?.takeIf { it.isNotBlank() }
                    ?: description?.takeIf { it.isNotBlank() },
                queryHint = existing.queryHint?.takeIf { it.isNotBlank() }
                    ?: queryHint?.takeIf { it.isNotBlank() },
                iconKey = existing.iconKey?.takeIf { it.isNotBlank() }
                    ?: MindSpaceHeuristics.guessIconKey(existing.name),
                isDynamic = true
            )
            if (updated != existing) {
                undo.recordCollection(existing.id)
                repository.saveCollection(updated)
            }
            return updated to false
        }
        val sortOrder = (repository.getCollections().maxOfOrNull { it.sortOrder } ?: 0) + 1
        val created = Collection(
            name = name,
            queryHint = queryHint?.takeIf { it.isNotBlank() } ?: name,
            iconKey = MindSpaceHeuristics.guessIconKey(name),
            description = description?.takeIf { it.isNotBlank() },
            isDynamic = true,
            sortOrder = sortOrder
        )
        undo.recordCollection(created.id)
        repository.saveCollection(created)
        return created to true
    }

    private fun resolveCollectionName(intent: MindSpaceIntent, default: String): String {
        val raw = intent.target?.takeIf { it.isNotBlank() }
            ?: intent.filter?.takeIf { it.isNotBlank() }
        return MindSpaceHeuristics.cleanCollectionName(raw) ?: default
    }

    private fun describeIntent(intent: MindSpaceIntent): String? {
        return listOfNotNull(
            intent.extra?.takeIf { it.isNotBlank() },
            intent.filter?.takeIf { it.isNotBlank() }
        ).map { it.trim() }
            .distinct()
            .joinToString(" · ")
            .take(160)
            .takeIf { it.isNotBlank() }
    }

    private suspend fun selectItems(intent: MindSpaceIntent, originalText: String): List<MindItem> {
        val active = repository.getAllOnce().filter { !it.isArchived }
        if (active.isEmpty()) return emptyList()
        val collections = repository.getCollections()
        val targetRaw = intent.target?.trim().orEmpty()
        val targetClean = MindSpaceHeuristics.stripLeadingArticles(targetRaw)
        val matchedCollection = if (targetClean.length >= 2) {
            collections.firstOrNull { col ->
                col.name.equals(targetClean, ignoreCase = true) ||
                    targetClean.contains(col.name, ignoreCase = true) ||
                    (col.name.length >= 2 && col.name.contains(targetClean, ignoreCase = true))
            }
        } else null

        val selected = LinkedHashMap<String, MindItem>()
        if (matchedCollection != null) {
            val ids = repository.getCollectionItemIds(matchedCollection.id).toSet()
            active.filter { it.id in ids }.forEach { selected[it.id] = it }
        }
        val terms = topicTerms(intent)
        if (terms.isNotEmpty()) {
            active.filter { itemMatchesTerms(it, terms) }.forEach { selected[it.id] = it }
        } else if (isWildcardRequest(intent, originalText)) {
            active.forEach { selected[it.id] = it }
        }
        return selected.values.toList()
    }

    private fun topicTerms(intent: MindSpaceIntent): List<String> {
        val source = listOfNotNull(intent.target, intent.filter).joinToString(" ")
        return tokenize(source)
            .filter { it.length >= 2 && it !in STOP_WORDS && !it.all { ch -> ch.isDigit() } }
            .map { stem(it) }
            .distinct()
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase(Locale.ITALIAN)
            .split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.isNotBlank() }

    private fun stem(token: String): String {
        if (token.length >= 5 && token.last() in "aeio") return token.dropLast(1)
        return token
    }

    private fun itemMatchesTerms(item: MindItem, terms: List<String>): Boolean {
        if (terms.isEmpty()) return false
        val haystack = buildSearchHaystack(item)
        return terms.any { haystack.contains(it) }
    }

    private fun buildSearchHaystack(item: MindItem): String {
        val parts = mutableListOf<String>()
        item.title?.let(parts::add)
        item.summary?.let(parts::add)
        item.category?.let(parts::add)
        item.extractedText?.let(parts::add)
        item.appLabel?.let(parts::add)
        item.location?.let(parts::add)
        parts.addAll(parseTags(item.tags))
        parts.addAll(decodeHighlights(item.highlights))
        item.attributesJson?.let(parts::add)
        return parts.joinToString(" ").lowercase(Locale.ITALIAN)
    }

    private fun collectionMatchesTerms(collection: Collection, terms: List<String>): Boolean {
        if (terms.isEmpty()) return false
        val nameLower = collection.name.lowercase(Locale.ITALIAN)
        val nameTokens = tokenize(collection.name).map { stem(it) }
        return terms.any { term ->
            nameLower.contains(term) ||
                nameTokens.any { it == term || it.startsWith(term) || term.startsWith(it) }
        }
    }

    private fun isWildcardRequest(intent: MindSpaceIntent, originalText: String): Boolean {
        val targetLower = intent.target?.trim()?.lowercase(Locale.ITALIAN).orEmpty()
        val filterLower = intent.filter?.trim()?.lowercase(Locale.ITALIAN).orEmpty()
        if (targetLower in WILDCARD_WORDS || filterLower in WILDCARD_WORDS) return true
        val text = originalText.lowercase(Locale.ITALIAN)
        val mentionsAll = text.contains("tutto ") || text.contains("tutti ") ||
            text.contains("tutte ") || text.contains(" tutto") || text.endsWith("tutto")
        return mentionsAll && topicTerms(intent).isEmpty()
    }

    private suspend fun currentBatchSize(): Int {
        val smallModel = runCatching { smallModelActiveProvider() }.getOrDefault(false)
        return if (smallModel) NANO_BATCH_SIZE else DEFAULT_BATCH_SIZE
    }

    // -----------------------------------------------------------------------
    // Prompt composizione e formattazione contesto
    // -----------------------------------------------------------------------

    private fun limitItemsForPrompt(items: List<MindItem>, maxChars: Int): List<MindItem> {
        val included = mutableListOf<MindItem>()
        var used = 0
        for (item in items) {
            val line = formatItemForPrompt(included.size + 1, item)
            if (included.isNotEmpty() && used + line.length > maxChars) break
            included.add(item)
            used += line.length
        }
        return included
    }

    private fun formatItemForPrompt(index: Int, item: MindItem): String {
        val title = item.title?.trim().orEmpty().ifBlank { "Elemento $index" }.take(80)
        val parts = mutableListOf("$index. $title")
        item.category?.takeIf { it.isNotBlank() }?.let { parts.add("categoria: ${it.take(30)}") }
        val summary = item.summary?.takeIf { it.isNotBlank() }
            ?: item.extractedText?.takeIf { it.isNotBlank() }
        summary?.let {
            parts.add(it.replace(Regex("""\s+"""), " ").trim().take(180))
        }
        val tags = parseTags(item.tags)
        if (tags.isNotEmpty()) parts.add("tag: ${tags.take(5).joinToString(", ")}")
        val attrs = readAttributes(item)
        if (attrs.isNotEmpty()) {
            parts.add(
                "attributi: " + attrs.entries.take(5).joinToString(", ") {
                    "${it.key}=${it.value.take(30)}"
                }
            )
        }
        return parts.joinToString(" | ")
    }

    private fun buildComposedTitle(intent: MindSpaceIntent): String {
        val raw = intent.extra?.takeIf { it.isNotBlank() }
            ?: intent.target?.takeIf { it.isNotBlank() }
            ?: "Proposta Mind Space"
        val cleaned = MindSpaceHeuristics.cleanCollectionName(raw) ?: "Proposta Mind Space"
        return cleaned.take(60)
    }

    private fun readAttributes(item: MindItem): Map<String, String> {
        val raw = item.attributesJson?.takeIf { it.isNotBlank() } ?: return emptyMap()
        return runCatching {
            val obj = JsonParser.parseString(raw).asJsonObject
            val map = LinkedHashMap<String, String>()
            obj.entrySet().forEach { (key, value) ->
                if (value.isJsonPrimitive) map[key] = value.asString
            }
            map
        }.getOrDefault(emptyMap())
    }

    companion object {

        private val gson = Gson()

        private const val NANO_BATCH_SIZE = 4
        private const val DEFAULT_BATCH_SIZE = 5
        private const val MAX_UNDO_STEPS = 10

        private val WILDCARD_WORDS = setOf(
            "tutto", "tutti", "tutte", "tutto il mind space", "all", "everything", "ogni cosa"
        )

        private val GENERIC_GROUP_NAMES = setOf(
            "tutto", "tutti", "tutte", "tutto il mind space", "elementi", "cose", "raccolta", "raccolte"
        )

        private val GENERIC_EXTRA_WORDS = setOf(
            "elenco", "lista", "raccolta", "collezione", "sezione", "generico", "generica"
        )

        private val ORCHESTRATOR_HINTS = listOf(
            "raggruppa", "unisci", "combina", "arricchisci",
            "in un elenco", "in una lista", "in una raccolta", "in una sezione",
            "metti il ", "metti la ", "metti i ", "metti le ",
            "aggiungi il ", "aggiungi la ", "aggiungi i ", "aggiungi le ",
            "genera ", "componi ", "prepara ", "organizza",
            "crea una raccolta", "crea raccolta", "crea una sezione", "crea una lista"
        )

        private val CREATE_CRITERIA_PREFIXES = listOf(
            "con ", "di ", "dei ", "delle ", "degli ", "che ", "per ", "in ", "da "
        )

        private val STOP_WORDS = setOf(
            "il", "lo", "la", "i", "gli", "le", "un", "uno", "una", "l",
            "di", "da", "in", "con", "su", "per", "tra", "fra", "a", "al", "ai", "alla", "alle",
            "agli", "allo", "del", "della", "dello", "dei", "degli", "delle", "nel", "nella",
            "nei", "negli", "nelle", "e", "o", "ed", "od", "che", "chi", "cui", "non",
            "tutto", "tutti", "tutta", "tutte", "ogni", "ognuno", "ognuna",
            "mio", "mia", "miei", "mie", "suo", "sua", "loro", "questo", "questa", "questi", "queste",
            "metti", "mettimi", "aggiungi", "aggiungimi", "estrai", "estraimi",
            "crea", "creami", "creare", "raggruppa", "raggruppami", "unisci", "uniscimi", "unire",
            "combina", "combinami", "componi", "componimi", "prepara", "preparami",
            "genera", "generami", "suggerisci", "suggeriscimi", "arricchisci", "arricchiscimi",
            "cerca", "cercami", "trova", "trovami", "vorrei", "puoi", "potresti", "riesci",
            "dammi", "dimmi", "fai", "aiutami", "cose", "elementi", "elemento",
            "raccolta", "raccolte", "collezione", "sezione", "elenco", "lista", "argomento",
            "categoria", "category", "tema", "generale", "generico", "tipo", "modo"
        )

        private const val HELP_MESSAGE =
            "Comando non riconosciuto. Esempi: \"unisci tutti i film in un elenco con il genere\", " +
                "\"raggruppa le ricette\", \"combinami le ricette in pasti equilibrati\", " +
                "\"metti il genere ai film\", \"crea raccolta Viaggi\", \"archivia eventi passati\", " +
                "\"annulla\"."

        private val SEARCH_PREFIX_REGEX = Regex(
            """^(?:cerca|cercami|trova|trovami)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )

        private val UNDO_REGEX = Regex(
            """^(?:annulla|annullami|annulla\s+ultima\s+operazione|annulla\s+l['’]ultima\s+operazione|undo)$""",
            RegexOption.IGNORE_CASE
        )

        private val COMMAND_VERBS = setOf(
            "sposta", "spostami", "spostare",
            "metti", "mettimi", "mettiamo", "assegna", "assegnami", "migra", "porta",
            "crea", "creami", "creare",
            "aggiungi", "aggiungimi",
            "tagga", "taggami",
            "archivia", "archiviami", "archiviare",
            "elimina", "eliminami", "cancella", "rimuovi", "svuota", "pulisci",
            "classifica", "riclassifica", "cataloga", "riprocessa", "rianalizza", "analizza",
            "organizza", "riordina",
            "unisci", "uniscimi", "unire", "accorpa",
            "combina", "combinami", "combinare",
            "raggruppa", "raggruppami", "raggruppare",
            "arricchisci", "arricchiscimi",
            "componi", "componimi", "comporre",
            "prepara", "preparami",
            "genera", "generami",
            "suggerisci", "suggeriscimi",
            "vorrei", "puoi", "potresti", "riesci", "aiutami", "fai", "dimmi", "chiedi",
            "annulla", "annullami", "undo"
        )

        private val CREATE_COLLECTION_REGEX = Regex(
            """^(?:crea|creami|creare|aggiungi)\s+(?:una\s+|un\s+)?(?:nuova\s+)?raccolta(?:\s+(?:chiamata|denominata|di|dal\s+nome))?\b\s*(.*)$""",
            RegexOption.IGNORE_CASE
        )

        private val ARCHIVE_PAST_EVENTS_REGEX = Regex(
            """^(?:archivia|archiviami|archiviare)\s+(?:tutti\s+)?(?:gli\s+|i\s+)?eventi(?:\s+passati)?$"""
        )

        private val DELETE_ARCHIVED_OLDER_REGEX = Regex(
            """^(?:elimina|eliminami|cancella|rimuovi|svuota|pulisci)\s+(?:tutti\s+)?(?:gli\s+|i\s+)?(?:elementi\s+|item\s+)?archiviat[io]\s+pi[uù]\s+vecchi\s+di\s+(\d+)\s+(giorn[oi]|settiman[ae]|mes[ei])$"""
        )

        private val DELETE_ARCHIVED_REGEX = Regex(
            """^(?:elimina|eliminami|cancella|rimuovi|svuota|pulisci)\s+(?:tutti\s+)?(?:gli\s+|i\s+)?(?:elementi\s+|item\s+)?archiviat[io](\s+.*)?$"""
        )

        private val EMPTY_ARCHIVE_REGEX = Regex(
            """^(?:svuota|pulisci)\s+(?:l'|il\s+)?archivio$"""
        )

        private val TAG_VERB_REGEX = Regex(
            """^(?:tagga|taggami)\s+(.+?)\s+con\s+(?:il\s+tag\s+)?(#?\S+)$""",
            RegexOption.IGNORE_CASE
        )

        private val ADD_TAG_REGEX = Regex(
            """^(?:aggiungi|aggiungimi|metti|apponi|dai)\s+(?:il\s+)?tag\s+(#?\S+)\s+(?:a|ad|al|ai|agli|alle)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )

        private val CLASSIFY_ALL_REGEX = Regex(
            """^(?:classifica|riclassifica|cataloga|riprocessa|rianalizza|analizza)\s+(?:tutto|tutti|tutto\s+il\s+mind\s+space|tutti\s+gli\s+(?:elementi|item))(?:\s+di\s+nuovo)?$"""
        )

        private val MOVE_TO_CATEGORY_REGEX = Regex(
            """^(?:sposta|spostami|metti|assegna|migra|porta|classifica)\s+(.+?)\s+(?:in|nella|alla|dentro|come)\s+(?:la\s+categoria\s+|categoria\s+)?(.+)$""",
            RegexOption.IGNORE_CASE
        )

        // -------------------------------------------------------------------
        // Filtro live condiviso (griglia + target dei comandi)
        // -------------------------------------------------------------------

        private val QUERY_DATE_FORMATS = listOf(
            "dd/MM/yyyy HH:mm",
            "dd/MM/yyyy",
            "dd/MM HH:mm",
            "dd/MM",
            "HH:mm",
            "dd MMM yyyy",
            "dd MMMM yyyy",
            "yyyy-MM-dd"
        )

        /**
         * Verifica se [query] compare in uno dei campi ricercabili dell'item:
         * `title`, `summary`, `extractedText`, `appLabel`, `category`, `attributesJson`,
         * tag, highlights e date formattate (`eventStart`, `eventEnd`, `createdAt`).
         */
        fun matchesQuery(item: MindItem, query: String): Boolean {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return true
            val q = trimmed.removePrefix("#").ifBlank { trimmed }

            val fields = buildList {
                item.title?.let(::add)
                item.summary?.let(::add)
                item.extractedText?.let(::add)
                item.appLabel?.let(::add)
                item.category?.let(::add)
                item.attributesJson?.let(::add)
                addAll(parseTags(item.tags))
                addAll(decodeHighlights(item.highlights))
                addAll(formattedDates(item))
            }
            return fields.any { it.contains(q, ignoreCase = true) }
        }

        private fun formattedDates(item: MindItem): List<String> {
            val timestamps = listOfNotNull(item.eventStart, item.eventEnd, item.createdAt)
            if (timestamps.isEmpty()) return emptyList()
            return timestamps.flatMap { millis ->
                QUERY_DATE_FORMATS.mapNotNull { pattern ->
                    runCatching {
                        SimpleDateFormat(pattern, Locale.ITALIAN).format(Date(millis))
                    }.getOrNull()
                }
            }
        }

        private fun parseTags(tagsJson: String?): List<String> {
            if (tagsJson.isNullOrBlank()) return emptyList()
            return runCatching {
                gson.fromJson(tagsJson, Array<String>::class.java)
                    ?.filter { it.isNotBlank() }
                    ?: emptyList()
            }.getOrDefault(emptyList())
        }

        private fun decodeHighlights(highlightsJson: String?): List<String> {
            if (highlightsJson.isNullOrBlank()) return emptyList()
            return runCatching {
                gson.fromJson(highlightsJson, Array<String>::class.java)
                    ?.filter { it.isNotBlank() }
                    ?: emptyList()
            }.getOrDefault(emptyList())
        }
    }
}
