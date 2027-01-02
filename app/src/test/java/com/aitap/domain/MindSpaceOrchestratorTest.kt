package com.aitap.domain

import com.aitap.ai.engine.AiEngine
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.aitap.ai.web.WebSearchResult
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.CollectionWithCount
import com.aitap.data.room.entities.ItemType
import com.aitap.data.room.entities.MindItem
import com.aitap.domain.repository.MindItemRepository
import com.aitap.domain.usecase.MindSpaceAction
import com.aitap.domain.usecase.MindSpaceCommandProcessor
import com.aitap.domain.usecase.MindSpaceCommandResult
import com.aitap.domain.usecase.MindSpaceHeuristics
import com.aitap.domain.usecase.MindSpaceIntentParser
import com.aitap.domain.usecase.SearchMindItemsUseCaseImpl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Test JVM puri (senza Android/Room) del mini-orchestratore del Mind Space:
 * parser CHIAVE: valore, esecuzione deterministica, undo, arricchimento web,
 * composizione risposta, espansione semantica della ricerca.
 */
class MindSpaceOrchestratorTest {

    // -----------------------------------------------------------------------
    // Parser intento e helper
    // -----------------------------------------------------------------------

    @Test
    fun parsesKeyValueIntentWithCommentsAndBullets() {
        val raw = """
            # intento
            - **ACTION:** merge_into_list
            - TARGET: Film
            - FILTER: film
            - EXTRA: genere
        """.trimIndent()

        val intent = MindSpaceIntentParser.parse(raw)

        assertNotNull(intent)
        assertEquals(MindSpaceAction.MERGE_INTO_LIST, intent!!.action)
        assertEquals("Film", intent.target)
        assertEquals("film", intent.filter)
        assertEquals("genere", intent.extra)
    }

    @Test
    fun parsesActionOnlyResponse() {
        val intent = MindSpaceIntentParser.parse("enrich_web")
        assertNotNull(intent)
        assertEquals(MindSpaceAction.ENRICH_WEB, intent!!.action)
        assertNull(intent.target)
    }

    @Test
    fun parsesIntentFromJsonFallback() {
        val raw = """{"ACTION":"compose_answer","TARGET":"Ricette","FILTER":"ricette","EXTRA":"pasti equilibrati"}"""
        val intent = MindSpaceIntentParser.parse(raw)
        assertEquals(MindSpaceAction.COMPOSE_ANSWER, intent?.action)
        assertEquals("pasti equilibrati", intent?.extra)
    }

    @Test
    fun cleansRequestedAttributesFromNaturalLanguage() {
        val attrs = MindSpaceIntentParser.parseRequestedAttributes("con il genere, l'anno e il regista")
        assertEquals(listOf("genere", "anno", "regista"), attrs)
    }

    @Test
    fun parsesAttributeValuesFromMultiplePairsOnOneLine() {
        val values = MindSpaceIntentParser.parseAttributeValues(
            "GENERE: Horror, ANNO: 2009",
            listOf("genere", "anno")
        )
        assertEquals("Horror", values["genere"])
        assertEquals("2009", values["anno"])
    }

    @Test
    fun ignoresPlaceholderAttributeValues() {
        val values = MindSpaceIntentParser.parseAttributeValues(
            "GENERE: NESSUNO\nANNO: 2010",
            listOf("genere", "anno")
        )
        assertNull(values["genere"])
        assertEquals("2010", values["anno"])
    }

    @Test
    fun parsesExpandedSearchTerms() {
        val terms = MindSpaceIntentParser.parseExpandedTerms(
            """
                TERM: libro
                TERM: fantascienza
                TERM: #spazio
            """.trimIndent()
        )
        assertEquals(listOf("libro", "fantascienza", "spazio"), terms)
    }

    @Test
    fun parsesGroupingAssignmentsFromBlocks() {
        val raw = """
            ITEM: 1
            COLLECTION: Film
            ---
            ITEM: 2
            COLLECTION: Ricette
            ---
            ITEM: 3
            COLLECTION: Film
        """.trimIndent()

        val assignments = MindSpaceIntentParser.parseGroupingAssignments(raw, batchSize = 3)

        assertEquals(
            listOf(0 to "Film", 1 to "Ricette", 2 to "Film"),
            assignments
        )
    }

    @Test
    fun parsesGroupingAssignmentsFallbackNumberedLines() {
        val raw = "1: Film\n2. Ricette"
        val assignments = MindSpaceIntentParser.parseGroupingAssignments(raw, batchSize = 2)
        assertEquals(listOf(0 to "Film", 1 to "Ricette"), assignments)
    }

    @Test
    fun localFallbackCoverMainItalianCommands() {
        val merge = MindSpaceIntentParser.localFallbackIntent(
            "unisci tutti i film in un elenco con il genere"
        )
        assertEquals(MindSpaceAction.MERGE_INTO_LIST, merge?.action)
        assertEquals("Film", merge?.target)
        assertEquals("genere", merge?.extra)

        val group = MindSpaceIntentParser.localFallbackIntent("raggruppa le ricette")
        assertEquals(MindSpaceAction.GROUP_BY_TOPIC, group?.action)
        assertEquals("Ricette", group?.target)

        val compose = MindSpaceIntentParser.localFallbackIntent(
            "combinami le ricette in pasti equilibrati"
        )
        assertEquals(MindSpaceAction.COMPOSE_ANSWER, compose?.action)
        assertEquals("pasti equilibrati", compose?.extra)

        val enrich = MindSpaceIntentParser.localFallbackIntent("metti il genere ai film")
        assertEquals(MindSpaceAction.ENRICH_WEB, enrich?.action)
        assertEquals("genere", enrich?.extra)
    }

    @Test
    fun cleansCollectionNamesAndGuessesIcons() {
        assertEquals(
            "Film",
            MindSpaceHeuristics.cleanCollectionName("tutti i film in un elenco con il genere")
        )
        assertEquals("movie", MindSpaceHeuristics.guessIconKey("Film da vedere"))
        assertEquals("restaurant", MindSpaceHeuristics.guessIconKey("Ricette"))
        assertEquals("flight", MindSpaceHeuristics.guessIconKey("Viaggi"))
    }

    @Test
    fun matchesQuerySearchesAttributesAndHighlights() {
        val item = MindItem(
            title = "Inception",
            category = "Film",
            attributesJson = """{"genere":"Thriller","anno":"2010"}""",
            highlights = """["Sogno dentro il sogno"]"""
        )
        assertTrue(MindSpaceCommandProcessor.matchesQuery(item, "thriller"))
        assertTrue(MindSpaceCommandProcessor.matchesQuery(item, "sogno"))
        assertFalse(MindSpaceCommandProcessor.matchesQuery(item, "commedia"))
    }

    // -----------------------------------------------------------------------
    // Orchestratore: comandi locali + undo
    // -----------------------------------------------------------------------

    @Test
    fun createCollectionIsUndoable() = runBlocking {
        val repository = FakeMindItemRepository()
        val processor = newProcessor(repository, fakeEngine { AiResponse(success = true, summary = "") })

        val result = processor.process("crea raccolta Viaggi")

        assertTrue(result is MindSpaceCommandResult.Executed)
        assertTrue((result as MindSpaceCommandResult.Executed).canUndo)
        assertEquals(1, repository.collections.size)
        assertEquals("Viaggi", repository.collections.values.first().name)

        val undo = processor.undoLast()
        assertTrue(undo is MindSpaceCommandResult.Executed)
        assertTrue(repository.collections.isEmpty())
    }

    @Test
    fun localMoveCommandIsUndoable() = runBlocking {
        val repository = FakeMindItemRepository()
        val item = MindItem(title = "Dentista", category = "Note", isProcessed = true)
        repository.insert(item)
        val processor = newProcessor(repository, fakeEngine { AiResponse(success = true, summary = "") })

        val result = processor.process("sposta dentista in Salute")
        assertTrue(result is MindSpaceCommandResult.Executed)
        assertEquals("Salute", repository.getById(item.id)?.category)

        processor.undoLast()
        assertEquals("Note", repository.getById(item.id)?.category)
    }

    // -----------------------------------------------------------------------
    // Orchestratore: enrich_web con batch/progresso e undo
    // -----------------------------------------------------------------------

    @Test
    fun enrichWebAddsAttributesAndTagsThenUndoRestoresItems() = runBlocking {
        val repository = FakeMindItemRepository()
        val inception = MindItem(
            type = ItemType.NOTE,
            title = "Inception",
            summary = "Film visto con Marco",
            category = "Film",
            isProcessed = true
        )
        val interstellar = MindItem(
            type = ItemType.NOTE,
            title = "Interstellar",
            summary = "Da rivedere",
            category = "Film",
            isProcessed = true
        )
        repository.insert(inception)
        repository.insert(interstellar)

        val engine = object : AiEngine {
            override val providerName = "Fake"
            override suspend fun isAvailable() = true
            override suspend fun analyze(request: AiRequest): AiResponse {
                return when {
                    request.prompt.contains("Attributi richiesti") -> AiResponse(
                        success = true,
                        summary = "GENERE: Thriller\nANNO: 2010"
                    )
                    request.prompt.contains("Translate the user's request") -> AiResponse(
                        success = true,
                        summary = "ACTION: enrich_web\nTARGET: Film\nFILTER: film\nEXTRA: genere, anno"
                    )
                    else -> AiResponse(success = false, error = "unexpected prompt")
                }
            }
        }
        val progress = mutableListOf<String>()
        val processor = MindSpaceCommandProcessor(
            repository = repository,
            aiEngineProvider = { engine },
            smallModelActiveProvider = { false },
            webSearchEnabledProvider = { true },
            webResultsProvider = {
                listOf(
                    WebSearchResult(
                        title = "Inception (2010) - Film",
                        snippet = "Thriller fantascientifico diretto da Christopher Nolan."
                    )
                )
            },
            nowProvider = { 1_700_000_000_000L }
        )

        val result = processor.process("metti il genere e l'anno ai film") { progress.add(it) }

        assertTrue("Atteso Executed, ottenuto $result", result is MindSpaceCommandResult.Executed)
        val executed = result as MindSpaceCommandResult.Executed
        assertTrue(executed.canUndo)
        assertTrue(progress.isNotEmpty())
        assertTrue(progress.any { it.contains("Arricchimento web") })

        val updatedInception = repository.getById(inception.id)!!
        val updatedInterstellar = repository.getById(interstellar.id)!!
        listOf(updatedInception, updatedInterstellar).forEach { updated ->
            assertNotNull(updated.attributesJson)
            assertTrue(updated.attributesJson!!.contains("\"genere\":\"Thriller\""))
            assertTrue(updated.attributesJson!!.contains("\"anno\":\"2010\""))
            val tags = updated.tags.orEmpty()
            assertTrue(tags.contains("thriller"))
            assertTrue(tags.contains("2010"))
        }
        // Le note personali non vengono sovrascritte.
        assertEquals("Film visto con Marco", updatedInception.summary)
        assertEquals("Da rivedere", updatedInterstellar.summary)
        assertEquals("Inception", updatedInception.title)

        val undo = processor.undoLast()
        assertTrue(undo is MindSpaceCommandResult.Executed)
        assertNull(repository.getById(inception.id)?.attributesJson)
        assertNull(repository.getById(interstellar.id)?.attributesJson)
        assertNull(repository.getById(inception.id)?.tags)
    }

    @Test
    fun enrichWebFailsWhenWebSearchIsDisabled() = runBlocking {
        val repository = FakeMindItemRepository()
        repository.insert(
            MindItem(
                title = "Inception",
                summary = "Film visto con Marco",
                category = "Film",
                isProcessed = true
            )
        )
        val engine = object : AiEngine {
            override val providerName = "Fake"
            override suspend fun isAvailable() = true
            override suspend fun analyze(request: AiRequest): AiResponse = AiResponse(
                success = true,
                summary = "ACTION: enrich_web\nTARGET: Film\nFILTER: film\nEXTRA: genere"
            )
        }
        val processor = MindSpaceCommandProcessor(
            repository = repository,
            aiEngineProvider = { engine },
            smallModelActiveProvider = { false },
            webSearchEnabledProvider = { false },
            webResultsProvider = { error("La ricerca web non deve essere eseguita") },
            nowProvider = { 1_700_000_000_000L }
        )

        val result = processor.process("metti il genere ai film")

        assertTrue("Atteso Failed, ottenuto $result", result is MindSpaceCommandResult.Failed)
        assertTrue((result as MindSpaceCommandResult.Failed).message.contains("Ricerca web disattivata"))
    }

    @Test
    fun mergeIntoListCreatesCollectionAndEnrichesItems() = runBlocking {
        val repository = FakeMindItemRepository()
        val movie = MindItem(
            title = "Alien",
            summary = "Horror spaziale",
            category = "Film",
            isProcessed = true
        )
        repository.insert(movie)
        val engine = object : AiEngine {
            override val providerName = "Fake"
            override suspend fun isAvailable() = true
            override suspend fun analyze(request: AiRequest): AiResponse {
                return when {
                    request.prompt.contains("Attributi richiesti") -> AiResponse(
                        success = true,
                        summary = "GENERE: Horror"
                    )
                    request.prompt.contains("Translate the user's request") -> AiResponse(
                        success = true,
                        summary = "ACTION: merge_into_list\nTARGET: Film\nFILTER: film\nEXTRA: genere"
                    )
                    else -> AiResponse(success = false, error = "unexpected prompt")
                }
            }
        }
        val processor = MindSpaceCommandProcessor(
            repository = repository,
            aiEngineProvider = { engine },
            smallModelActiveProvider = { false },
            webSearchEnabledProvider = { true },
            webResultsProvider = {
                listOf(WebSearchResult("Alien - Wikipedia", "Film horror del 1979."))
            },
            nowProvider = { 1_700_000_000_000L }
        )

        val result = processor.process("unisci tutti i film in un elenco con il genere")

        assertTrue("Atteso Executed, ottenuto $result", result is MindSpaceCommandResult.Executed)
        val collection = repository.collections.values.firstOrNull { it.name == "Film" }
        assertNotNull(collection)
        assertEquals(listOf(movie.id), repository.getCollectionItemIds(collection!!.id))
        assertTrue(repository.getById(movie.id)?.attributesJson?.contains("Horror") == true)
        assertTrue(repository.getById(movie.id)?.tags?.contains("horror") == true)
        assertTrue(processor.hasUndo())

        processor.undoLast()
        assertNull(repository.getById(movie.id)?.attributesJson)
        assertTrue(repository.collections.isEmpty())
    }

    // -----------------------------------------------------------------------
    // Orchestratore: compose_answer + salvataggio nota + undo
    // -----------------------------------------------------------------------

    @Test
    fun composeAnswerShowsProposalAndSavingCreatesUndoableNote() = runBlocking {
        val repository = FakeMindItemRepository()
        val recipe = MindItem(
            type = ItemType.NOTE,
            title = "Pasta al pomodoro",
            summary = "Primo piatto semplice",
            category = "Ricette",
            isProcessed = true
        )
        repository.insert(recipe)
        val answerText = "Pasti equilibrati\n- Pranzo: Pasta al pomodoro\n- Cena: Insalata"
        val engine = object : AiEngine {
            override val providerName = "Fake"
            override suspend fun isAvailable() = true
            override suspend fun analyze(request: AiRequest): AiResponse {
                return when {
                    request.prompt.contains("Translate the user's request") -> AiResponse(
                        success = true,
                        summary = "ACTION: compose_answer\nTARGET: Ricette\nFILTER: ricette\nEXTRA: pasti equilibrati"
                    )
                    request.prompt.contains("Rispondi alla richiesta dell'utente") -> AiResponse(
                        success = true,
                        summary = answerText
                    )
                    else -> AiResponse(success = false, error = "unexpected prompt")
                }
            }
        }
        val processor = newProcessor(repository, engine)

        val result = processor.process("combinami le ricette in pasti equilibrati")

        assertTrue("Atteso Executed, ottenuto $result", result is MindSpaceCommandResult.Executed)
        val executed = result as MindSpaceCommandResult.Executed
        val composed = executed.composedAnswer
        assertNotNull(composed)
        assertEquals(answerText, composed!!.text)
        assertEquals(listOf(recipe.id), composed.sourceItemIds)

        val saveResult = processor.saveComposedAnswer(composed)
        assertTrue(saveResult is MindSpaceCommandResult.Executed)
        val savedNote = repository.items.values.firstOrNull { it.type == ItemType.NOTE && it.id != recipe.id }
        assertNotNull(savedNote)
        assertEquals(answerText, savedNote!!.extractedText)
        val collection = repository.collections.values.firstOrNull { it.name == "Ricette" }
        assertNotNull(collection)
        assertTrue(repository.getCollectionItemIds(collection!!.id).contains(savedNote.id))

        val undo = processor.undoLast()
        assertTrue(undo is MindSpaceCommandResult.Executed)
        assertNull(repository.getById(savedNote.id))
    }

    @Test
    fun unknownCommandReportsHelp() = runBlocking {
        val repository = FakeMindItemRepository()
        val processor = newProcessor(repository, fakeEngine { AiResponse(success = false, error = "no ai") })

        val result = processor.process("raggruppa tutto")

        // Fallback locale/grammaticale: comando riconosciuto ma nessun elemento.
        assertTrue(result is MindSpaceCommandResult.Failed)
    }

    // -----------------------------------------------------------------------
    // Ricerca ibrida
    // -----------------------------------------------------------------------

    @Test
    fun searchUseCaseExpandsQueryAndMatchesRelatedItems() = runBlocking {
        val repository = FakeMindItemRepository()
        val dune = MindItem(
            title = "Dune",
            summary = "Romanzo di fantascienza",
            category = "Libri",
            isProcessed = true
        )
        val movie = MindItem(
            title = "Inception",
            summary = "Film thriller",
            category = "Film",
            isProcessed = true
        )
        repository.insert(dune)
        repository.insert(movie)
        val engine = object : AiEngine {
            override val providerName = "Fake"
            override suspend fun isAvailable() = true
            override suspend fun analyze(request: AiRequest): AiResponse =
                AiResponse(success = true, summary = "TERM: libro\nTERM: fantascienza\nTERM: film")
        }
        val useCase = SearchMindItemsUseCaseImpl(repository) { engine }

        val terms = useCase.expandQuery("hail mary")

        assertEquals(listOf("libro", "fantascienza", "film"), terms)
        assertTrue(useCase.matches(dune, "hail mary", terms))
        assertTrue(useCase.matches(movie, "hail mary", terms))
        assertFalse(useCase.matches(dune, "inesistente", emptyList()))

        val merged = useCase.searchWithExpandedTerms("hail mary", listOf("fantascienza"))
            .first()
        assertEquals(listOf(dune.id), merged.map { it.id })
        val local = useCase.search("dune").first()
        assertEquals(listOf(dune.id), local.map { it.id })
    }

    // -----------------------------------------------------------------------
    // Fake repository / helpers
    // -----------------------------------------------------------------------

    private fun fakeEngine(block: () -> AiResponse): AiEngine = object : AiEngine {
        override val providerName = "Fake"
        override suspend fun isAvailable() = true
        override suspend fun analyze(request: AiRequest): AiResponse = block()
    }

    private fun newProcessor(
        repository: FakeMindItemRepository,
        engine: AiEngine
    ): MindSpaceCommandProcessor = MindSpaceCommandProcessor(
        repository = repository,
        aiEngineProvider = { engine },
        smallModelActiveProvider = { false },
        webSearchEnabledProvider = { true },
        webResultsProvider = { emptyList() },
        nowProvider = { 1_700_000_000_000L }
    )

    private class FakeMindItemRepository : MindItemRepository {

        val items = LinkedHashMap<String, MindItem>()
        val collections = LinkedHashMap<String, Collection>()
        private val joins = LinkedHashSet<Pair<String, String>>() // (itemId, collectionId)

        override suspend fun insert(item: MindItem) {
            items[item.id] = item
        }

        override suspend fun update(item: MindItem) {
            items[item.id] = item
        }

        override suspend fun delete(item: MindItem) {
            items.remove(item.id)
            joins.removeAll { it.first == item.id }
        }

        override suspend fun getById(id: String): MindItem? = items[id]

        override fun getAll(): Flow<List<MindItem>> = flowOf(items.values.toList())

        override fun getUnprocessed(): Flow<List<MindItem>> =
            flowOf(items.values.filter { !it.isProcessed })

        override fun getByCategory(category: String): Flow<List<MindItem>> =
            flowOf(items.values.filter { it.category?.contains(category, ignoreCase = true) == true })

        override suspend fun clearAll() {
            items.clear()
            joins.clear()
        }

        override suspend fun archiveById(id: String, archived: Boolean) {
            items[id]?.let { items[id] = it.copy(isArchived = archived) }
        }

        override suspend fun archivePastEvents(nowMillis: Long) {
            items.replaceAll { _, item ->
                if (item.type == ItemType.EVENT && item.eventStart != null && item.eventStart < nowMillis) {
                    item.copy(isArchived = true)
                } else item
            }
        }

        override suspend fun deleteArchivedOlderThan(cutoffMillis: Long) {
            val ids = items.values
                .filter { it.isArchived && it.updatedAt < cutoffMillis }
                .map { it.id }
            ids.forEach { id ->
                items.remove(id)
                joins.removeAll { it.first == id }
            }
        }

        override suspend fun deleteAllArchived() {
            val ids = items.values.filter { it.isArchived }.map { it.id }
            ids.forEach { id ->
                items.remove(id)
                joins.removeAll { it.first == id }
            }
        }

        override suspend fun updateCategoryAndTags(id: String, category: String?, tagsJson: String?) {
            items[id]?.let { items[id] = it.copy(category = category, tags = tagsJson) }
        }

        override fun getUpcomingEvents(nowMillis: Long): Flow<List<MindItem>> =
            flowOf(
                items.values
                    .filter { it.eventStart != null && it.eventStart >= nowMillis && !it.isArchived }
                    .sortedBy { it.eventStart }
            )

        override suspend fun getAllOnce(): List<MindItem> = items.values.toList()

        override fun searchLocal(query: String): Flow<List<MindItem>> =
            flowOf(items.values.filter { MindSpaceCommandProcessor.matchesQuery(it, query) })

        override suspend fun getUnassignedItems(): List<MindItem> =
            items.values.filter { item ->
                if (item.isArchived) {
                    false
                } else {
                    !item.isProcessed || joins.none { it.first == item.id }
                }
            }

        override suspend fun getItemsWithImageOnDisk(): List<MindItem> =
            items.values.filter { !it.imagePath.isNullOrBlank() }

        override suspend fun markImageDeleted(id: String, nowMillis: Long) {
            items[id]?.let {
                items[id] = it.copy(
                    imagePath = null,
                    thumbPath = null,
                    hasImageOnDisk = false,
                    updatedAt = nowMillis
                )
            }
        }

        override fun getCollectionsWithCount(): Flow<List<CollectionWithCount>> =
            flowOf(
                collections.values.map { collection ->
                    CollectionWithCount(
                        collection = collection,
                        itemCount = joins.count { it.second == collection.id && items[it.first]?.isArchived != true }
                    )
                }
            )

        override suspend fun getCollections(): List<Collection> = collections.values.toList()

        override suspend fun getCollection(id: String): Collection? = collections[id]

        override suspend fun getCollectionByName(name: String): Collection? =
            collections.values.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

        override suspend fun saveCollection(collection: Collection) {
            collections[collection.id] = collection
        }

        override suspend fun deleteCollection(collectionId: String) {
            collections.remove(collectionId)
            joins.removeAll { it.second == collectionId }
        }

        override suspend fun getCollectionItemIds(collectionId: String): List<String> =
            joins.filter { it.second == collectionId }.map { it.first }

        override fun observeCollectionItemIds(collectionId: String): Flow<List<String>> =
            flowOf(joins.filter { it.second == collectionId }.map { it.first })

        override suspend fun addItemsToCollection(collectionId: String, itemIds: List<String>) {
            itemIds.distinct().forEach { joins.add(it to collectionId) }
        }

        override suspend fun removeItemsFromCollection(collectionId: String, itemIds: List<String>) {
            itemIds.forEach { joins.remove(it to collectionId) }
        }

        override suspend fun createCollection(name: String): Boolean {
            val trimmed = name.trim()
            if (trimmed.isBlank()) return false
            if (collections.values.any { it.name.equals(trimmed, ignoreCase = true) }) return false
            val collection = Collection(name = trimmed)
            collections[collection.id] = collection
            return true
        }
    }
}
