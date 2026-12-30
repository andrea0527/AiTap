package com.aitap.data.repository

import com.aitap.data.room.daos.CollectionDao
import com.aitap.data.room.daos.MindItemDao
import com.aitap.data.room.daos.TagDao
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.CollectionWithCount
import com.aitap.data.room.entities.MindItem
import com.aitap.data.room.entities.MindItemCollection
import com.aitap.domain.repository.MindItemRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull

/**
 * Implementazione concreta di MindItemRepository.
 *
 * Delegata ai DAO Room. Le raccolte dinamiche e le associazioni in batch
 * passano da [collectionDao], mentre ricerca e gestione file da [mindItemDao].
 */
class MindItemRepositoryImpl(
    private val mindItemDao: MindItemDao,
    private val tagDao: TagDao,
    private val collectionDao: CollectionDao
) : MindItemRepository {

    override suspend fun insert(item: MindItem) = mindItemDao.insert(item)
    override suspend fun update(item: MindItem) = mindItemDao.update(item)
    override suspend fun delete(item: MindItem) = mindItemDao.delete(item)
    override suspend fun getById(id: String): MindItem? = mindItemDao.getById(id)

    override fun getAll(): Flow<List<MindItem>> = mindItemDao.getAll()
    override fun getUnprocessed(): Flow<List<MindItem>> = mindItemDao.getUnprocessed()
    override fun getByCategory(category: String): Flow<List<MindItem>> =
        mindItemDao.getByCategory(category)

    override suspend fun clearAll() = mindItemDao.clearAll()

    // -----------------------------------------------------------------------
    // Archivio, ricerca e gestione file
    // -----------------------------------------------------------------------

    override suspend fun archiveById(id: String, archived: Boolean) =
        mindItemDao.archiveById(id, archived)

    override suspend fun archivePastEvents(nowMillis: Long) =
        mindItemDao.archivePastEvents(nowMillis)

    override suspend fun deleteArchivedOlderThan(cutoffMillis: Long) =
        mindItemDao.deleteArchivedOlderThan(cutoffMillis)

    override suspend fun deleteAllArchived() = mindItemDao.deleteAllArchived()

    override suspend fun updateCategoryAndTags(id: String, category: String?, tagsJson: String?) =
        mindItemDao.updateCategoryAndTags(id, category, tagsJson)

    override fun getUpcomingEvents(nowMillis: Long): Flow<List<MindItem>> =
        mindItemDao.getUpcomingEvents(nowMillis)

    override suspend fun getAllOnce(): List<MindItem> = mindItemDao.getAllOnce()

    override fun searchLocal(query: String): Flow<List<MindItem>> {
        val escaped = escapeLike(query.trim())
        return if (escaped.isEmpty()) mindItemDao.getAll() else mindItemDao.search(escaped)
    }

    private fun escapeLike(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

    override suspend fun getUnassignedItems(): List<MindItem> =
        mindItemDao.getUnassignedItems()

    override suspend fun getItemsWithImageOnDisk(): List<MindItem> =
        mindItemDao.getItemsWithImageOnDisk()

    override suspend fun markImageDeleted(id: String, nowMillis: Long) =
        mindItemDao.markImageDeleted(id, nowMillis)

    // -----------------------------------------------------------------------
    // Raccolte dinamiche
    // -----------------------------------------------------------------------

    override fun getCollectionsWithCount(): Flow<List<CollectionWithCount>> =
        collectionDao.getAllWithCount()

    override suspend fun getCollections(): List<Collection> = collectionDao.getAllOnce()

    override suspend fun getCollection(id: String): Collection? = collectionDao.getById(id)

    override suspend fun getCollectionByName(name: String): Collection? =
        collectionDao.findByName(name.trim())

    override suspend fun saveCollection(collection: Collection) =
        collectionDao.insert(collection)

    override suspend fun deleteCollection(collectionId: String) {
        collectionDao.getById(collectionId)?.let { collectionDao.delete(it) }
    }

    override suspend fun getCollectionItemIds(collectionId: String): List<String> =
        collectionDao.getItemIds(collectionId)

    override fun observeCollectionItemIds(collectionId: String): Flow<List<String>> =
        collectionDao.observeItemIds(collectionId)

    override suspend fun addItemsToCollection(collectionId: String, itemIds: List<String>) {
        val ids = itemIds.distinct()
        if (ids.isEmpty()) return
        collectionDao.insertItemCollections(ids.map { MindItemCollection(it, collectionId) })
    }

    override suspend fun removeItemsFromCollection(collectionId: String, itemIds: List<String>) {
        val ids = itemIds.distinct()
        if (ids.isEmpty()) return
        collectionDao.removeItems(collectionId, ids)
    }

    override suspend fun createCollection(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return false
        val existing = collectionDao.getAllOnce()
        if (existing.any { it.name.equals(trimmed, ignoreCase = true) }) return false
        collectionDao.insert(Collection(name = trimmed))
        return true
    }
}
