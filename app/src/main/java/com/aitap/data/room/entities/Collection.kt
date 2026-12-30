package com.aitap.data.room.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Collezione (cartella intelligente) del Mind Space.
 *
 * queryHint contiene un suggerimento di query AppSearch o testo libero usato
 * per raggruppare automaticamente gli item per somiglianza semantica.
 *
 * I campi opzionali (iconKey, description, isDynamic, isPinned, sortOrder)
 * supportano le raccolte dinamiche create e riorganizzate dall'AI.
 */
@Entity(tableName = "collections")
data class Collection(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),

    val name: String,
    val queryHint: String? = null,   // es. "viaggio estate" o query AppSearch
    val color: Int = 0xFF00695C.toInt(),
    val createdAt: Long = System.currentTimeMillis(),

    /** Chiave icona per la UI (es. "movie", "restaurant", "flight", "work", "folder"). */
    val iconKey: String? = null,

    /** Descrizione breve della raccolta (es. criteri o consegna). */
    val description: String? = null,

    /** True se la raccolta è stata creata/gestita automaticamente dall'AI. */
    @ColumnInfo(defaultValue = "0")
    val isDynamic: Boolean = false,

    /** True se la raccolta deve restare in evidenza nella strip. */
    @ColumnInfo(defaultValue = "0")
    val isPinned: Boolean = false,

    /** Ordine manuale/dinamico nella strip delle raccolte. */
    @ColumnInfo(defaultValue = "0")
    val sortOrder: Int = 0
)
