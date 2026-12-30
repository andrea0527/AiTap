package com.aitap.data.room.daos

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.CollectionWithCount
import com.aitap.data.room.entities.MindItemCollection
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(collection: Collection)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(collections: List<Collection>)

    @Update
    suspend fun update(collection: Collection)

    @Delete
    suspend fun delete(collection: Collection)

    /** Tutte le raccolte ordinate per pin, ordine manuale e nome. */
    @Query("SELECT * FROM collections ORDER BY isPinned DESC, sortOrder ASC, name ASC")
    fun getAll(): Flow<List<Collection>>

    /** Snapshot una tantum di tutte le raccolte (per orchestrazione/worker). */
    @Query("SELECT * FROM collections ORDER BY isPinned DESC, sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<Collection>

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun getById(id: String): Collection?

    @Query("SELECT * FROM collections WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): Collection?

    /**
     * Raccolte con conteggio degli item non archiviati associati tramite
     * mind_item_collections. Query osservabile dalla UI.
     */
    @Query(
        """
        SELECT c.*,
               (SELECT COUNT(*)
                  FROM mind_item_collections mic
                  INNER JOIN mind_items mi ON mi.id = mic.itemId
                 WHERE mic.collectionId = c.id AND mi.isArchived = 0) AS itemCount
          FROM collections c
         ORDER BY c.isPinned DESC, c.sortOrder ASC, c.name ASC
        """
    )
    fun getAllWithCount(): Flow<List<CollectionWithCount>>

    // -----------------------------------------------------------------------
    // Associazione item <-> raccolta (mind_item_collections)
    // -----------------------------------------------------------------------

    @Query("SELECT itemId FROM mind_item_collections WHERE collectionId = :collectionId")
    suspend fun getItemIds(collectionId: String): List<String>

    @Query("SELECT itemId FROM mind_item_collections WHERE collectionId = :collectionId")
    fun observeItemIds(collectionId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemCollections(refs: List<MindItemCollection>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemCollection(ref: MindItemCollection)

    @Query("DELETE FROM mind_item_collections WHERE collectionId = :collectionId AND itemId IN (:itemIds)")
    suspend fun removeItems(collectionId: String, itemIds: List<String>)

    @Query("DELETE FROM mind_item_collections WHERE collectionId = :collectionId")
    suspend fun clearItems(collectionId: String)

    @Query("DELETE FROM mind_item_collections WHERE itemId = :itemId")
    suspend fun clearCollectionsForItem(itemId: String)

    @Query("DELETE FROM collections")
    suspend fun clearAll()
}
