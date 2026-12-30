package com.aitap.domain.usecase

import android.graphics.Bitmap

/**
 * Use case: acquisizione silenziosa screenshot tramite AccessibilityService.
 *
 * Restituisce una [Bitmap] dello schermo corrente oppure null in caso di errore
 * (es. servizio non abilitato, intervallo minimo tra screenshot non rispettato).
 *
 * Implementazione reale: [com.aitap.domain.usecase.CaptureScreenshotUseCaseImpl].
 */
interface CaptureScreenshotUseCase {

    suspend fun capture(): Bitmap?
}
