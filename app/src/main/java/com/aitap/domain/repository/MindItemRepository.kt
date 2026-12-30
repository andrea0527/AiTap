package com.aitap.domain.repository

import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.CollectionWithCount
import com.aitap.data.room.entities.MindItem
import kotlinx.coroutines.flow.Flow

/**
 * Interfaccia del repository per gli elementi del Mind Space.
 *
 * Espone operazioni di lettura/scrittura astratte dal database Room.
 * Le implementazioni concrete risiedono nel layer dati (data.repository).
 */
interface MindItemRepository {

    suspend fun insert(item: MindItem)
    suspend fun update(item: MindItem)
    suspend fun delete(item: MindItem)
    suspend fun getById(id: String): MindItem?

    fun getAll(): Flow<List<MindItem>>
    fun getUnprocessed(): Flow<List<MindItem>>
    fun getByCategory(category: String): Flow<List<MindItem>>

    suspend fun clearAll()

    // -----------------------------------------------------------------------
    // Archivio, ricerca e gestione file (nuovo Mind Space)
    // -----------------------------------------------------------------------

    /** Archivia o ripristina un item per ID. */
    suspend fun archiveById(id: String, archived: Boolean)

    /** Archivia automaticamente gli eventi con eventStart precedente a [nowMillis]. */
    suspend fun archivePastEvents(nowMillis: Long)

    /** Elimina definitivamente gli item archiviati più vecchi di [cutoffMillis]. */
    suspend fun deleteArchivedOlderThan(cutoffMillis: Long)

    /** Elimina definitivamente tutti gli item archiviati. */
    suspend fun deleteAllArchived()

    /** Aggiorna categoria e tag (JSON) di un item per ID. */
    suspend fun updateCategoryAndTags(id: String, category: String?, tagsJson: String?)

    /** Eventi futuri non archiviati (eventStart >= nowMillis), ordinati per inizio. */
    fun getUpcomingEvents(nowMillis: Long): Flow<List<MindItem>>

    /** Snapshot di tutti gli item (per orchestrazione AI in background). */
    suspend fun getAllOnce(): List<MindItem>

    /** Ricerca full-text locale istantanea su title/summary/category/tags/highlights/extractedText/attributesJson. */
    fun searchLocal(query: String): Flow<List<MindItem>>

    /** Item non ancora assegnati a una raccolta oppure non processati. */
    suspend fun getUnassignedItems(): List<MindItem>

    /** Item con imagePath non nullo (per la futura gestione spazio). */
    suspend fun getItemsWithImageOnDisk(): List<MindItem>

    /** Segna un item come privo di screenshot su disco. */
    suspend fun markImageDeleted(id: String, nowMillis: Long = System.currentTimeMillis())

    // -----------------------------------------------------------------------
    // Raccolte dinamiche
    // -----------------------------------------------------------------------

    /** Raccolte osservabili con conteggio item attivi. */
    fun getCollectionsWithCount(): Flow<List<CollectionWithCount>>

    /** Snapshot di tutte le raccolte. */
    suspend fun getCollections(): List<Collection>

    suspend fun getCollection(id: String): Collection?
    suspend fun getCollectionByName(name: String): Collection?

    /** Inserisce o aggiorna una raccolta. */
    suspend fun saveCollection(collection: Collection)

    suspend fun deleteCollection(collectionId: String)

    suspend fun getCollectionItemIds(collectionId: String): List<String>
    fun observeCollectionItemIds(collectionId: String): Flow<List<String>>

    /** Associa in batch uno o più item a una raccolta (idempotente). */
    suspend fun addItemsToCollection(collectionId: String, itemIds: List<String>)

    /** Rimuove in batch uno o più item da una raccolta. */
    suspend fun removeItemsFromCollection(collectionId: String, itemIds: List<String>)

    /**
     * Crea una nuova raccolta con il nome indicato.
     *
     * @return true se la raccolta è stata creata, false se esisteva già.
     */
    suspend fun createCollection(name: String): Boolean
}
