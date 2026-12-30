package com.aitap.data.room.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aitap.data.room.typeconverters.AppTypeConverters
import java.util.UUID

/**
 * Entità principale del Mind Space.
 *
 * Ogni screenshot, nota, link o evento proposto dall'AI è un MindItem.
 * AppSearch indicizza separatamente gli stessi documenti per ricerca semantica
 * (embedding ML Kit + full-text su title/extractedText/summary).
 *
 * Campi critici per il ciclo di vita:
 * - id: UUID generato in Kotlin (chiave primaria, stabile nel tempo).
 * - packageName / appLabel / sourceUrl: contesto sorgente (Flusso B).
 * - isProcessed: true dopo classificazione AI, generazione embedding e indicizzazione AppSearch.
 * - isArchived: true se l'item è archiviato (nascosto dal Mind Space attivo, ripristinabile).
 * - embeddingId: riferimento al documento AppSearch corrispondente.
 */
@Entity(
    tableName = "mind_items",
    indices = [
        Index(value = ["createdAt"]),
        Index(value = ["packageName"]),
        Index(value = ["category"]),
        Index(value = ["isProcessed"])
    ]
)
@TypeConverters(AppTypeConverters::class)
data class MindItem(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),

    val type: ItemType = ItemType.SCREENSHOT,

    val title: String? = null,
    val summary: String? = null,               // riassunto generato dall'AI
    val highlights: String? = null,            // JSON List<String> dei punti chiave rilevanti scelti dall'AI
    val extractedText: String? = null,         // testo manuale/legacy (nessun OCR automatico)
    val imagePath: String? = null,             // path file interno app (scoped storage)
    val thumbPath: String? = null,             // path miniatura

    // contesto sorgente (Flusso B - doppio tap dentro un'app)
    val packageName: String? = null,
    val appLabel: String? = null,
    val sourceUrl: String? = null,             // URL esatto estratto dalla barra indirizzi browser
    val detectedLinks: String? = null,         // JSON List<String> di link rilevati

    // catalogazione semantica
    val category: String? = null,
    val tags: String? = null,                  // JSON List<String>
    val confidence: Float = 0f,                // confidenza classificazione AI (0-1)

    // riferimento evento calendario (se rilevate date future)
    val eventStart: Long? = null,   // epoch ms
    val eventEnd: Long? = null,
    val location: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,

    // promemoria proattivo rilevato dall'AI (quando l'utente deve fare qualcosa)
    val reminderTitle: String? = null,
    val reminderAt: Long? = null,             // epoch ms: quando inviare la notifica
    val reminderDueAt: Long? = null,          // epoch ms: scadenza dell'azione
    val reminderLeadMinutes: Int? = null,     // anticipo (minuti) rispetto alla scadenza
    @ColumnInfo(defaultValue = "0")
    val reminderDone: Boolean = false,        // completato o dismesso dall'utente
    val reminderNotifiedAt: Long? = null,     // epoch ms dell'ultima notifica inviata

    // collegamento AppSearch
    val embeddingId: String? = null,           // doc id in AppSearch
    val isProcessed: Boolean = false,          // true dopo classificazione AI/embedding

    // attributi strutturati estratti via AI/web (es. {"genere":"Horror","anno":"2009"})
    val attributesJson: String? = null,

    // true se il file immagine è ancora presente su disco (aggiornato quando lo screenshot viene eliminato)
    @ColumnInfo(defaultValue = "0")
    val hasImageOnDisk: Boolean = false,

    // archivio: true se l'item è stato archiviato (nascosto dal Mind Space attivo)
    val isArchived: Boolean = false,

    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
