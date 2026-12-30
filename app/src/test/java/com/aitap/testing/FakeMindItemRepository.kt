package com.aitap.testing

import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.CollectionWithCount
import com.aitap.data.room.entities.MindItem
import com.aitap.domain.repository.MindItemRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Repository in memoria per i test JVM puri: simula le operazioni Room usate
 * dalla gestione screenshot senza dipendenze Android.
 */
class FakeMindItemRepository : MindItemRepository {

    val items = LinkedHashMap<String, MindItem>()

    override suspend fun insert(item: MindItem) {
        items[item.id] = item
    }

    override suspend fun update(item: MindItem) {
        items[item.id] = item
    }

    override suspend fun delete(item: MindItem) {
        items.remove(item.id)
    }

    override suspend fun getById(id: String): MindItem? = items[id]

    override fun getAll(): Flow<List<MindItem>> = flowOf(items.values.toList())

    override fun getUnprocessed(): Flow<List<MindItem>> =
        flowOf(items.values.filter { !it.isProcessed })

    override fun getByCategory(category: String): Flow<List<MindItem>> =
        flowOf(items.values.filter { it.category?.contains(category, ignoreCase = true) == true })

    override suspend fun clearAll() {
        items.clear()
    }

    override suspend fun archiveById(id: String, archived: Boolean) {
        items[id]?.let { items[id] = it.copy(isArchived = archived) }
    }

    override suspend fun archivePastEvents(nowMillis: Long) = Unit

    override suspend fun deleteArchivedOlderThan(cutoffMillis: Long) = Unit

    override suspend fun deleteAllArchived() {
        items.values.filter { it.isArchived }.map { it.id }.forEach { items.remove(it) }
    }

    override suspend fun updateCategoryAndTags(id: String, category: String?, tagsJson: String?) {
        items[id]?.let { items[id] = it.copy(category = category, tags = tagsJson) }
    }

    override fun getUpcomingEvents(nowMillis: Long): Flow<List<MindItem>> =
        flowOf(
            items.values.filter {
                it.eventStart != null && it.eventStart >= nowMillis && !it.isArchived
            }
        )

    override suspend fun getAllOnce(): List<MindItem> = items.values.toList()

    override fun searchLocal(query: String): Flow<List<MindItem>> = flowOf(emptyList())

    override suspend fun getUnassignedItems(): List<MindItem> = items.values.toList()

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

    override fun getCollectionsWithCount(): Flow<List<CollectionWithCount>> = flowOf(emptyList())

    override suspend fun getCollections(): List<Collection> = emptyList()

    override suspend fun getCollection(id: String): Collection? = null

    override suspend fun getCollectionByName(name: String): Collection? = null

    override suspend fun saveCollection(collection: Collection) = Unit

    override suspend fun deleteCollection(collectionId: String) = Unit

    override suspend fun getCollectionItemIds(collectionId: String): List<String> = emptyList()

    override fun observeCollectionItemIds(collectionId: String): Flow<List<String>> =
        flowOf(emptyList())

    override suspend fun addItemsToCollection(collectionId: String, itemIds: List<String>) = Unit

    override suspend fun removeItemsFromCollection(collectionId: String, itemIds: List<String>) = Unit

    override suspend fun createCollection(name: String): Boolean = false
}
