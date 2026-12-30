package com.aitap.data.room.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Foto QR conservata per debug (solo se toggle "Conserva foto QR per debug" abilitato).
 *
 * Gli scatti sono salvati in una cartella dedicata dell'app (scoped storage)
 * e visualizzabili tramite visualizzatore rapido nelle impostazioni.
 */
@Entity(tableName = "qr_debug_photos")
data class QrDebugPhoto(
    @PrimaryKey
    val id: String = java.util.UUID.randomUUID().toString(),

    val filePath: String,
    val takenAt: Long = System.currentTimeMillis()
)
