package com.aitap.data.room.entities

import androidx.room.Embedded

/**
 * Proiezione di una [Collection] con il numero di item attivi associati
 * (usata dalla strip delle raccolte del Mind Space).
 */
data class CollectionWithCount(
    @Embedded
    val collection: Collection,
    val itemCount: Int
)
