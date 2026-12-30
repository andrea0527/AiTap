package com.aitap.data.room.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Tag etichetta per catalogazione flessibile degli item del Mind Space.
 *
 * Un tag può essere applicato a molti item (relazione molti-a-molti tramite
 * MindItemTag).
 */
@Entity(tableName = "tags")
data class Tag(
    @PrimaryKey
    val id: String = java.util.UUID.randomUUID().toString(),

    val name: String,
    val color: Int = 0xFF6200EE.toInt(), // colore espressivo M3
    val createdAt: Long = System.currentTimeMillis()
)
