package com.aitap.domain.usecase

import com.aitap.data.room.entities.MindItem

/**
 * Implementazione stub di ClassifyItemUseCase.
 *
 * Sostituita in M5/M6 con layer AiEngine (Gemini Nano / BYOK + fallback regex).
 */
class ClassifyItemUseCaseImpl : ClassifyItemUseCase {

    override suspend fun classify(item: MindItem): MindItem {
        // TODO M5/M6: implementare classificazione AI
        return item.copy(isProcessed = true)
    }
}
