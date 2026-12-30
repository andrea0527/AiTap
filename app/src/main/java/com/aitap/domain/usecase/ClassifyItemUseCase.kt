package com.aitap.domain.usecase

import com.aitap.data.room.entities.MindItem

/**
 * Use case: classificazione AI di un item del Mind Space.
 *
 * Implementato in M5/M6 (AiEngine + embeddings + AppSearch).
 */
interface ClassifyItemUseCase {

    suspend fun classify(item: MindItem): MindItem
}
