package com.aitap.domain.usecase

import com.aitap.data.datastore.SettingsDataStore
import com.aitap.domain.repository.MindItemRepository
import kotlinx.coroutines.flow.first
import java.io.File

/**
 * Gestisce il ciclo di vita separato tra screenshot PNG e nota del Mind Space.
 *
 * Quando l'utente sceglie di non conservare gli screenshot, dopo il salvataggio
 * il file PNG viene eliminato e gli item salvati mantengono tutti i contenuti
 * testuali con `imagePath = null`, `thumbPath = null` e `hasImageOnDisk = false`.
 *
 * Un singolo PNG può essere condiviso da più item (multi-selezione): prima di
 * eliminare il file si verifica che nessun altro elemento lo referenzi ancora.
 */
object ScreenshotRetention {

    /**
     * Applica la preferenza "Conserva screenshot dopo il salvataggio" agli item
     * appena inseriti. Se la conservazione è attiva non modifica nulla.
     *
     * @param fallbackPaths percorsi noti dal flusso di cattura, utili anche se
     * l'inserimento di un item non è andato a buon fine.
     */
    suspend fun releaseAfterSaveIfDisabled(
        settings: SettingsDataStore,
        repository: MindItemRepository,
        savedItemIds: List<String>,
        fallbackPaths: List<String> = emptyList()
    ) {
        val keep = runCatching { settings.keepScreenshotsAfterSave.first() }.getOrDefault(false)
        if (keep) return
        releaseImages(
            repository = repository,
            itemIds = savedItemIds,
            fallbackPaths = fallbackPaths
        )
    }

    /**
     * Azzera i riferimenti immagine sugli item indicati ed elimina i file non
     * più referenziati da nessun elemento del Mind Space (incluse le miniature).
     */
    suspend fun releaseImages(
        repository: MindItemRepository,
        itemIds: List<String>,
        fallbackPaths: List<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val ids = itemIds.distinct()
        val savedItems = ids.mapNotNull { id ->
            runCatching { repository.getById(id) }.getOrNull()
        }
        val paths = buildList {
            savedItems.forEach { item ->
                item.imagePath?.takeIf { it.isNotBlank() }?.let(::add)
                item.thumbPath?.takeIf { it.isNotBlank() }?.let(::add)
            }
            fallbackPaths.filterTo(this) { it.isNotBlank() }
        }.distinct()

        ids.forEach { id ->
            runCatching { repository.markImageDeleted(id, nowMillis) }
        }
        if (paths.isEmpty()) return

        // In caso di lettura fallita non eliminiamo file per sicurezza.
        val remaining = runCatching { repository.getAllOnce() }.getOrNull() ?: return
        for (path in paths) {
            val stillReferenced = remaining.any { item ->
                item.imagePath == path || item.thumbPath == path
            }
            if (!stillReferenced) {
                runCatching { File(path).delete() }
            }
        }
    }
}
