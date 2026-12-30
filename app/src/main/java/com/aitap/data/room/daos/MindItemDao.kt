package com.aitap.data.room.daos

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitap.data.room.entities.MindItem
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object per MindItem.
 *
 * Espone operazioni CRUD e query di lettura reattive (Flow) per il Mind Space.
 * Le query restituiscono Flow<List<MindItem>> per aggiornare automaticamente
 * l'UI Compose quando il database cambia.
 */
@Dao
interface MindItemDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: MindItem)

    @Update
    suspend fun update(item: MindItem)

    @Delete
    suspend fun delete(item: MindItem)

    /** Tutti gli item ordinati per creazione (più recenti primi). */
    @Query("SELECT * FROM mind_items ORDER BY createdAt DESC")
    fun getAll(): Flow<List<MindItem>>

    /** Snapshot una tantum di tutti gli item (per orchestrazione/worker). */
    @Query("SELECT * FROM mind_items ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<MindItem>

    /** Recupero per ID (es. apertura dettaglio screenshot). */
    @Query("SELECT * FROM mind_items WHERE id = :id")
    suspend fun getById(id: String): MindItem?

    /** Item non ancora classificati dall'AI (da processare in batch). */
    @Query("SELECT * FROM mind_items WHERE isProcessed = 0 ORDER BY createdAt ASC")
    fun getUnprocessed(): Flow<List<MindItem>>

    /** Item per categoria (es. filtro chip espressivo). */
    @Query("SELECT * FROM mind_items WHERE category LIKE '%' || :category || '%' ORDER BY createdAt DESC")
    fun getByCategory(category: String): Flow<List<MindItem>>

    /**
     * Ricerca full-text locale istantanea su tutti i campi testuali:
     * title, summary, category, tags, highlights, extractedText, attributesJson.
     * La query deve arrivare con i caratteri jolly SQL già neutralizzati.
     */
    @Query(
        """
        SELECT * FROM mind_items
         WHERE isArchived = 0 AND (
               title LIKE '%' || :query || '%' ESCAPE '\'
            OR summary LIKE '%' || :query || '%' ESCAPE '\'
            OR category LIKE '%' || :query || '%' ESCAPE '\'
            OR tags LIKE '%' || :query || '%' ESCAPE '\'
            OR highlights LIKE '%' || :query || '%' ESCAPE '\'
            OR extractedText LIKE '%' || :query || '%' ESCAPE '\'
            OR attributesJson LIKE '%' || :query || '%' ESCAPE '\'
         )
         ORDER BY createdAt DESC
        """
    )
    fun search(query: String): Flow<List<MindItem>>

    /**
     * Item attivi non ancora assegnati a nessuna raccolta, oppure non ancora
     * processati dall'AI: sono i candidati al raggruppamento automatico.
     */
    @Query(
        """
        SELECT * FROM mind_items
         WHERE isArchived = 0
           AND (isProcessed = 0 OR id NOT IN (SELECT itemId FROM mind_item_collections))
         ORDER BY createdAt ASC
        """
    )
    suspend fun getUnassignedItems(): List<MindItem>

    /** Item con screenshot ancora referenziato su disco (gestione spazio). */
    @Query("SELECT * FROM mind_items WHERE imagePath IS NOT NULL AND imagePath != '' ORDER BY createdAt ASC")
    suspend fun getItemsWithImageOnDisk(): List<MindItem>

    /** Svuota tutto (uso debug / reset app personale). */
    @Query("DELETE FROM mind_items")
    suspend fun clearAll()

    // -----------------------------------------------------------------------
    // Archivio e raccolte (nuovo Mind Space)
    // -----------------------------------------------------------------------

    /** Archivia o ripristina un item per ID. */
    @Query("UPDATE mind_items SET isArchived = :archived WHERE id = :id")
    suspend fun archiveById(id: String, archived: Boolean)

    /**
     * Archivia automaticamente gli eventi passati:
     * ItemType.EVENT con eventStart non nullo e precedente a [nowMillis].
     */
    @Query(
        "UPDATE mind_items SET isArchived = 1 " +
            "WHERE type = 'EVENT' AND eventStart IS NOT NULL " +
            "AND eventStart < :nowMillis AND isArchived = 0"
    )
    suspend fun archivePastEvents(nowMillis: Long)

    /** Elimina definitivamente gli item archiviati più vecchi di [cutoffMillis]. */
    @Query("DELETE FROM mind_items WHERE isArchived = 1 AND updatedAt < :cutoffMillis")
    suspend fun deleteArchivedOlderThan(cutoffMillis: Long)

    /** Elimina definitivamente tutti gli item archiviati. */
    @Query("DELETE FROM mind_items WHERE isArchived = 1")
    suspend fun deleteAllArchived()

    /** Aggiorna categoria e tag (JSON) di un item per ID. */
    @Query("UPDATE mind_items SET category = :category, tags = :tagsJson WHERE id = :id")
    suspend fun updateCategoryAndTags(id: String, category: String?, tagsJson: String?)

    /**
     * Marca un item come privo di immagine su disco (dopo l'eliminazione dello
     * screenshot) e azzera i riferimenti ai file.
     */
    @Query(
        "UPDATE mind_items SET imagePath = NULL, thumbPath = NULL, " +
            "hasImageOnDisk = 0, updatedAt = :nowMillis WHERE id = :id"
    )
    suspend fun markImageDeleted(id: String, nowMillis: Long)

    /** Eventi futuri non archiviati (eventStart >= nowMillis), ordinati per inizio. */
    @Query(
        "SELECT * FROM mind_items WHERE eventStart IS NOT NULL " +
            "AND eventStart >= :nowMillis AND isArchived = 0 " +
            "ORDER BY eventStart ASC"
    )
    fun getUpcomingEvents(nowMillis: Long): Flow<List<MindItem>>
}
