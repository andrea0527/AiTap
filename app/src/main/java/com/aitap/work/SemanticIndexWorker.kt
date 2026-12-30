package com.aitap.work

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.aitap.data.datastore.SettingsDataStore
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.ItemType
import com.aitap.data.room.entities.MindItem
import com.aitap.data.room.entities.MindItemCollection
import com.aitap.di.AiBackend
import com.aitap.di.AppContainer
import com.aitap.domain.reminder.ReminderPlanner
import com.aitap.domain.reminder.ReminderScheduler
import com.aitap.domain.usecase.MindSpaceHeuristics
import com.aitap.domain.usecase.MindSpaceIntentParser
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Worker di catalogazione AI e indicizzazione semantica del Mind Space.
 *
 * Tutta l'elaborazione pesante avviene qui, in background (WorkManager), mai
 * all'apertura dell'app. Ad ogni esecuzione:
 *
 * 1. Archivia automaticamente gli eventi già passati
 *    ([com.aitap.data.room.daos.MindItemDao.archivePastEvents]).
 * 2. Legge gli item [MindItem] non ancora processati (`isProcessed == false`).
 * 3. Per ciascun item invoca [AppContainer.aiEngine] (Gemini Nano → BYOK)
 *    passando testo/contesto e l'immagine decodificata se presente, poi
 *    aggiorna in Room: categoria, tag, riassunto, titolo (se vuoto),
 *    eventuali campi evento (`type = EVENT`, `eventStart`, `eventEnd`,
 *    `location`) e `isProcessed = true`.
 * 4. Prepara l'eventuale embedding/indicizzazione semantica dell'item.
 */
class SemanticIndexWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val appDatabase by lazy { AppContainer.appDatabase }
    private val gson by lazy { Gson() }

    override suspend fun doWork(): Result {
        Timber.i("SemanticIndexWorker: avvio catalogazione AI in background")

        val dao = appDatabase.mindItemDao()

        // 1. Archiviazione automatica degli eventi passati (sempre prima di tutto).
        val nowMillis = System.currentTimeMillis()
        try {
            dao.archivePastEvents(nowMillis)
        } catch (e: Exception) {
            Timber.e(e, "SemanticIndexWorker: archiviazione eventi passati fallita")
        }

        // In modalità "Solo QR" non deve partire nessuna chiamata AI.
        if (AppContainer.settingsDataStore.aiMode.first() == SettingsDataStore.AI_MODE_QR_ONLY) {
            Timber.i("SemanticIndexWorker: modalità Solo QR attiva, nessuna catalogazione AI")
            return Result.success()
        }

        // 2. Item non ancora catalogati.
        val unprocessed = dao.getUnprocessed().firstOrNull() ?: emptyList()
        if (unprocessed.isEmpty()) {
            Timber.i("SemanticIndexWorker: nessun item da catalogare")
        } else {
            Timber.i("SemanticIndexWorker: %d item da catalogare", unprocessed.size)
            var processed = 0
            for (item in unprocessed) {
                if (processItem(item)) processed++
            }
            Timber.i("SemanticIndexWorker: completato. %d/%d item catalogati", processed, unprocessed.size)
        }

        // 3. Raggruppamento automatico in raccolte dinamiche (solo con AI attiva).
        runCatching { groupUnassignedItems() }
            .onFailure { Timber.w(it, "SemanticIndexWorker: raggruppamento raccolte fallito") }

        return Result.success()
    }

    /**
     * Raggruppa in background gli item non ancora assegnati a una raccolta,
     * confrontando titoli/categorie con le raccolte esistenti. I batch sono
     * piccoli (3-5 item) quando è attivo Gemini Nano, più ampi con gli altri
     * motori. Le modifiche sono solo su `collections` e `mind_item_collections`.
     */
    private suspend fun groupUnassignedItems() {
        val collectionDao = appDatabase.collectionDao()
        val unassigned = appDatabase.mindItemDao().getUnassignedItems()
        if (unassigned.isEmpty()) return
        val backends = runCatching { AppContainer.activeBackends() }.getOrDefault(emptyList())
        if (backends.isEmpty()) return
        val batchSize = if (backends.contains(AiBackend.GEMINI_NANO)) {
            NANO_GROUP_BATCH_SIZE
        } else {
            DEFAULT_GROUP_BATCH_SIZE
        }
        val collections = collectionDao.getAllOnce().toMutableList()
        var nextSortOrder = (collections.maxOfOrNull { it.sortOrder } ?: 0) + 1

        for (batch in unassigned.chunked(batchSize)) {
            val existingNames = collections.map { it.name }.distinct()
            val prompt = buildGroupingPrompt(batch, existingNames)
            val response = withContext(Dispatchers.IO) {
                runCatching {
                    AppContainer.aiEngine.analyze(
                        AiRequest(
                            prompt = prompt,
                            feature = "Raggruppamento",
                            freeform = true
                        )
                    )
                }.getOrNull()
            }
            val raw = response?.takeIf { it.success }?.let { res ->
                res.summary?.takeIf { it.isNotBlank() }
                    ?: res.rawJson?.takeIf { it.isNotBlank() }
            }
            val assignments = if (raw != null) {
                MindSpaceIntentParser.parseGroupingAssignments(raw, batch.size)
            } else {
                emptyList()
            }

            val resolved = LinkedHashMap<Int, String>()
            assignments.forEach { (index, name) ->
                if (index in batch.indices && !resolved.containsKey(index)) {
                    resolved[index] = name
                }
            }
            // Fallback deterministico: un item con categoria nota va nella
            // raccolta omonima (creata se assente) se il modello non lo assegna.
            batch.forEachIndexed { index, item ->
                if (!resolved.containsKey(index)) {
                    item.category?.trim()?.takeIf { it.isNotBlank() }?.let { category ->
                        resolved[index] = category
                    }
                }
            }
            if (resolved.isEmpty()) continue

            for ((index, suggested) in resolved) {
                val item = batch.getOrNull(index) ?: continue
                val name = MindSpaceHeuristics.cleanCollectionName(suggested) ?: suggested.trim()
                if (name.isBlank()) continue
                val collection = collections.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?: Collection(
                        name = name,
                        queryHint = name,
                        iconKey = MindSpaceHeuristics.guessIconKey(name),
                        description = "Raggruppamento automatico in background",
                        isDynamic = true,
                        sortOrder = nextSortOrder++
                    ).also { created ->
                        collectionDao.insert(created)
                        collections.add(created)
                    }
                collectionDao.insertItemCollections(
                    listOf(MindItemCollection(itemId = item.id, collectionId = collection.id))
                )
            }
        }
    }

    private fun buildGroupingPrompt(
        batch: List<MindItem>,
        existingCollections: List<String>
    ): String = buildString {
        appendLine("Organize these Mind Space items into collections.")
        appendLine("Reply ONLY with plain-text blocks separated by --- (no markdown, no JSON, no explanations):")
        appendLine("ITEM: <number>")
        appendLine("COLLECTION: <short collection name in Italian>")
        appendLine("Rules:")
        appendLine("- Prefer an existing collection when the item clearly belongs to it.")
        appendLine("- Create a new short collection name (max 3 words) only if no existing collection fits.")
        appendLine("- Group items about the same topic under the same collection name.")
        appendLine("- Every item must appear once.")
        if (existingCollections.isNotEmpty()) {
            appendLine("Existing collections: ${existingCollections.take(30).joinToString(", ")}")
        }
        appendLine()
        appendLine("Items:")
        batch.forEachIndexed { index, item ->
            val title = item.title?.trim().orEmpty()
                .ifBlank { "Elemento ${index + 1}" }
                .take(80)
            val parts = mutableListOf("${index + 1}. $title")
            item.category?.takeIf { it.isNotBlank() }?.let {
                parts.add("categoria: ${it.take(30)}")
            }
            item.summary?.takeIf { it.isNotBlank() }?.let {
                parts.add(it.replace(Regex("""\s+"""), " ").trim().take(120))
            }
            parseTags(item.tags).takeIf { it.isNotEmpty() }?.let { tags ->
                parts.add("tag: ${tags.take(5).joinToString(", ")}")
            }
            appendLine(parts.joinToString(" | "))
        }
        appendLine()
        append("ITEM:")
    }.trimEnd()

    private fun parseTags(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            gson.fromJson(raw, Array<String>::class.java)?.filter { it.isNotBlank() } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    /**
     * Esegue l'analisi AI di un singolo item e salva su Room il risultato.
     *
     * @return true se l'item è stato catalogato e salvato con `isProcessed = true`.
     */
    private suspend fun processItem(item: MindItem): Boolean {
        return try {
            val bitmap = decodeItemImage(item)
            val prompt = buildPrompt(item)

            val response = withContext(Dispatchers.IO) {
                AppContainer.aiEngine.analyze(
                    AiRequest(
                        prompt = prompt,
                        imageBitmap = bitmap,
                        feature = "Catalogazione"
                    )
                )
            }

            if (!response.success) {
                Timber.w(
                    "SemanticIndexWorker: analisi fallita per %s: %s",
                    item.id,
                    response.error
                )
                return false
            }

            var updated = applyAnalysis(item, response)

            // Embedding/indicizzazione semantica (placeholder finché AppSearch
            // / ML Kit embeddings non verranno reintegrati).
            val embeddingId = generateAndStoreEmbedding(buildEmbeddingText(updated))
            if (embeddingId != null) {
                updated = updated.copy(embeddingId = embeddingId)
            }

            appDatabase.mindItemDao().insert(updated)
            runCatching { ReminderScheduler.sync(applicationContext, updated) }
                .onFailure { Timber.w(it, "SemanticIndexWorker: sync promemoria fallito") }
            Timber.d("SemanticIndexWorker: catalogato item %s → %s", updated.id, updated.category)
            true
        } catch (e: Exception) {
            Timber.e(e, "SemanticIndexWorker: errore processamento item ${item.id}")
            false
        }
    }

    /** Decodifica l'immagine associata all'item, se presente e leggibile. */
    private suspend fun decodeItemImage(item: MindItem): Bitmap? {
        val path = item.imagePath?.takeIf { it.isNotBlank() } ?: return null
        return withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }
    }

    /** Costruisce il prompt di contesto per il motore AI. */
    private fun buildPrompt(item: MindItem): String = buildString {
        item.appLabel?.takeIf { it.isNotBlank() }?.let {
            append("App: ").append(it).append('\n')
        }
        item.sourceUrl?.takeIf { it.isNotBlank() }?.let {
            append("URL: ").append(it).append('\n')
        }
        item.title?.takeIf { it.isNotBlank() }?.let {
            append("Titolo: ").append(it).append('\n')
        }
        val text = item.extractedText?.takeIf { it.isNotBlank() }
            ?: item.summary?.takeIf { it.isNotBlank() }
        if (text != null) {
            append("Contenuto:\n").append(text.take(1500))
        }
    }.trim()

    /** Applica la risposta AI all'item, aggiornando solo i campi previsti. */
    private fun applyAnalysis(item: MindItem, response: AiResponse): MindItem {
        val now = System.currentTimeMillis()

        val titleFromAi = response.extractedKeyInfo
            ?.lineSequence()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotBlank() }
            ?.take(70)

        val updatedTags = if (response.tags.isNotEmpty()) {
            gson.toJson(response.tags)
        } else {
            item.tags
        }

        val updatedLinks = if (response.detectedLinks.isNotEmpty()) {
            gson.toJson(response.detectedLinks)
        } else {
            item.detectedLinks
        }

        val updatedHighlights = if (response.highlights.isNotEmpty()) {
            gson.toJson(response.highlights)
        } else {
            item.highlights
        }

        var updated = item.copy(
            title = item.title?.takeIf { it.isNotBlank() } ?: titleFromAi,
            summary = response.summary?.takeIf { it.isNotBlank() } ?: item.summary,
            highlights = updatedHighlights,
            category = response.categorySuggested?.takeIf { it.isNotBlank() } ?: item.category,
            tags = updatedTags,
            detectedLinks = updatedLinks,
            isProcessed = true,
            updatedAt = now
        )

        // Eventuale evento rilevato: valorizza i campi calendario.
        val firstEvent = response.parsedEvents.firstOrNull()
        if (response.hasFutureEvents && firstEvent != null) {
            val startMillis = parseIsoToMillis(firstEvent.startIsoDateTime)
            if (startMillis != null) {
                val endMillis = firstEvent.endIsoDateTime
                    ?.let { parseIsoToMillis(it) }
                    ?: (startMillis + 3_600_000L)

                updated = updated.copy(
                    type = ItemType.EVENT,
                    title = updated.title?.takeIf { it.isNotBlank() } ?: firstEvent.title,
                    eventStart = startMillis,
                    eventEnd = endMillis,
                    location = firstEvent.location?.takeIf { it.isNotBlank() } ?: updated.location,
                    confidence = maxOf(updated.confidence, firstEvent.confidence)
                )
            }
        }

        // Promemoria proattivo: pianifica l'avviso prima della scadenza.
        val planned = ReminderPlanner.plan(
            reminder = response.reminder,
            nowMillis = now,
            fallbackTitle = updated.title?.takeIf { it.isNotBlank() }?.take(60) ?: "Promemoria"
        )
        if (planned != null) {
            updated = updated.copy(
                reminderTitle = planned.title,
                reminderAt = planned.reminderAt,
                reminderDueAt = planned.dueAt,
                reminderLeadMinutes = planned.leadMinutes,
                reminderDone = false,
                reminderNotifiedAt = null
            )
        }

        return updated
    }

    /** Parsing tollerante di date ISO 8601 (con o senza fuso/offset) in epoch millis. */
    private fun parseIsoToMillis(isoDateTime: String): Long? {
        val value = isoDateTime.trim()
        if (value.isEmpty()) return null

        return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching {
                LocalDateTime.parse(value)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
    }

    private fun buildEmbeddingText(item: MindItem): String {
        return listOfNotNull(
            item.title,
            item.extractedText,
            item.summary,
            item.category,
            item.tags?.let {
                runCatching { gson.fromJson(it, Array<String>::class.java)?.joinToString(" ") }.getOrNull()
            }
        ).joinToString(" ")
    }

    private suspend fun generateAndStoreEmbedding(text: String): String? {
        return withContext(Dispatchers.Default) {
            try {
                Timber.d("Indicizzazione testuale preparata per %d caratteri", text.length)
                null
            } catch (e: Exception) {
                Timber.e(e, "Errore generazione embedding")
                null
            }
        }
    }

    companion object {
        const val WORKER_NAME = "SemanticIndexWorker"

        /** Nome univoco del lavoro immediato (una tantum) di catalogazione. */
        const val IMMEDIATE_WORK_NAME = "SemanticIndexWorker_immediate"

        /** Batch piccoli per Gemini Nano (limiti di contesto/latenza on-device). */
        private const val NANO_GROUP_BATCH_SIZE = 4
        private const val DEFAULT_GROUP_BATCH_SIZE = 8
    }
}
